package com.roni.mintlink.net

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.wifi.WifiManager
import android.os.Environment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.UUID
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLSocket
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

data class DiscoveredLaptop(val name: String, val ip: String, val version: String)

data class HelloInfo(
    val name: String,
    val version: String,
    val session: String,
    val screenWidth: Int,
    val screenHeight: Int,
    val fingerprint: String,
    val warnings: List<String>,
)

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data object Connecting : ConnectionState

    /** TLS + hello done; waiting for pairing code (or auth). */
    data class AwaitingPairing(val hello: HelloInfo) : ConnectionState
    data class Connected(val hello: HelloInfo) : ConnectionState
    data class Failed(val message: String) : ConnectionState
}

data class TransferProgress(
    val fileName: String,
    val sentBytes: Long,
    val totalBytes: Long,
    val uploading: Boolean,
) {
    val fraction: Float
        get() = if (totalBytes <= 0) 0f else (sentBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
}

/**
 * TLS client for the MintLink receiver. One connection at a time.
 *
 * Trust model: the receiver uses a self-signed certificate. On first
 * pairing the user compares the fingerprint code on both screens; after
 * that the fingerprint is pinned and verified on every connection.
 */
class MintLinkClient(
    private val context: Context,
    private val scope: CoroutineScope,
    private val phoneName: String,
) {
    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val state: StateFlow<ConnectionState> = _state

    private val _frame = MutableStateFlow<Bitmap?>(null)
    val frame: StateFlow<Bitmap?> = _frame

    private val _messages = MutableSharedFlow<JSONObject>(extraBufferCapacity = 64)
    val messages: SharedFlow<JSONObject> = _messages

    private val _transfer = MutableStateFlow<TransferProgress?>(null)
    val transfer: StateFlow<TransferProgress?> = _transfer

    @Volatile private var socket: SSLSocket? = null
    @Volatile private var output: OutputStream? = null
    private var readerJob: Job? = null
    private var writerJob: Job? = null
    private var pingJob: Job? = null

    // All socket writes go through this queue on an IO thread. Callers
    // run on the Android main thread, where writing to a socket throws
    // NetworkOnMainThreadException; queueing here makes send() safe to
    // call from anywhere and keeps frames in order.
    @Volatile private var writeQueue: Channel<ByteArray>? = null
    @Volatile private var mailbox: ReplyMailbox? = null
    @Volatile private var lastIp: String? = null

    @Volatile private var helloInfo: HelloInfo? = null

    // Incoming file transfer (laptop -> phone, incl. screenshots).
    private var incomingName: String? = null
    private var incomingSize: Long = 0
    private var incomingReceived: Long = 0
    private var incomingStream: FileOutputStream? = null
    private var incomingFile: File? = null

    // ---- Discovery ---------------------------------------------------------

    suspend fun discover(timeoutMs: Long = 3000): List<DiscoveredLaptop> =
        withContext(Dispatchers.IO) {
            val wifi = context.applicationContext
                .getSystemService(Context.WIFI_SERVICE) as? WifiManager
            val multicastLock = wifi?.createMulticastLock("mintlink-discovery")?.apply {
                setReferenceCounted(false)
                runCatching { acquire() }
            }
            val found = linkedMapOf<String, DiscoveredLaptop>()
            var udp: DatagramSocket? = null
            try {
                udp = DatagramSocket().apply {
                    broadcast = true
                    soTimeout = 400
                }
                val payload = Protocol.DISCOVERY_MAGIC.toByteArray(Charsets.UTF_8)
                val targets = mutableListOf("255.255.255.255")
                runCatching {
                    val dhcp = wifi?.dhcpInfo
                    if (dhcp != null && dhcp.ipAddress != 0 && dhcp.netmask != 0) {
                        val broadcast = (dhcp.ipAddress and dhcp.netmask) or dhcp.netmask.inv()
                        val bytes = byteArrayOf(
                            (broadcast and 0xFF).toByte(),
                            (broadcast shr 8 and 0xFF).toByte(),
                            (broadcast shr 16 and 0xFF).toByte(),
                            (broadcast shr 24 and 0xFF).toByte(),
                        )
                        targets += InetAddress.getByAddress(bytes).hostAddress ?: ""
                    }
                }
                for (target in targets.filter { it.isNotBlank() }.distinct()) {
                    runCatching {
                        udp.send(
                            DatagramPacket(
                                payload, payload.size,
                                InetAddress.getByName(target), Protocol.DISCOVERY_PORT,
                            ),
                        )
                    }
                }
                val deadline = System.currentTimeMillis() + timeoutMs
                val buffer = ByteArray(2048)
                while (System.currentTimeMillis() < deadline) {
                    val packet = DatagramPacket(buffer, buffer.size)
                    try {
                        udp.receive(packet)
                    } catch (e: Exception) {
                        continue
                    }
                    runCatching {
                        val json = JSONObject(String(packet.data, 0, packet.length, Charsets.UTF_8))
                        if (json.optString("app") == "mintlink") {
                            val ip = packet.address.hostAddress ?: return@runCatching
                            found[ip] = DiscoveredLaptop(
                                name = json.optString("name", "Linux Mint"),
                                ip = ip,
                                version = json.optString("version", ""),
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                // Discovery is best-effort; manual IP entry always works.
            } finally {
                runCatching { udp?.close() }
                runCatching { multicastLock?.release() }
            }
            found.values.toList()
        }

    // ---- Connection --------------------------------------------------------

    /**
     * Opens TLS, verifies the pinned fingerprint when [pinnedFingerprint]
     * is given, and performs the hello handshake.
     */
    suspend fun connect(ip: String, pinnedFingerprint: String?): HelloInfo =
        withContext(Dispatchers.IO) {
            disconnectInternal(sendBye = false)
            _state.value = ConnectionState.Connecting
            var capturedFingerprint: String? = null
            val trustManager = object : X509TrustManager {
                override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) = Unit
                override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {
                    capturedFingerprint = Protocol.fingerprintCode(chain[0].encoded)
                }

                override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
            }
            val sslContext = SSLContext.getInstance("TLS").apply {
                init(null, arrayOf<TrustManager>(trustManager), SecureRandom())
            }
            val sslSocket = sslContext.socketFactory.createSocket() as SSLSocket
            try {
                sslSocket.connect(InetSocketAddress(ip, Protocol.PORT), 6000)
                sslSocket.enabledProtocols =
                    sslSocket.supportedProtocols.filter { it == "TLSv1.2" || it == "TLSv1.3" }
                        .toTypedArray()
                sslSocket.startHandshake()
                val fingerprint = capturedFingerprint
                    ?: throw IllegalStateException("No certificate received from laptop")
                if (pinnedFingerprint != null &&
                    !fingerprint.equals(pinnedFingerprint, ignoreCase = true)
                ) {
                    throw SecurityException(
                        "Fingerprint mismatch: this is not the paired laptop",
                    )
                }
                socket = sslSocket
                output = sslSocket.outputStream
                lastIp = ip
                mailbox = ReplyMailbox()
                startWriter(sslSocket)
                startReader(sslSocket)
                sendOrThrow(Protocol.hello(phoneName))
                val hello = mailbox!!.await(setOf("hello_ok"), 8000)
                    ?: throw IllegalStateException("Laptop did not answer")
                val screen = hello.optJSONObject("screen")
                val warnings = mutableListOf<String>()
                hello.optJSONArray("warnings")?.let { array ->
                    for (i in 0 until array.length()) warnings += array.optString(i)
                }
                val info = HelloInfo(
                    name = hello.optString("name", "Linux Mint"),
                    version = hello.optString("version", ""),
                    session = hello.optString("session", "unknown"),
                    screenWidth = screen?.optInt("w", 0) ?: 0,
                    screenHeight = screen?.optInt("h", 0) ?: 0,
                    fingerprint = fingerprint,
                    warnings = warnings,
                )
                helloInfo = info
                _state.value = ConnectionState.AwaitingPairing(info)
                info
            } catch (e: Exception) {
                runCatching { sslSocket.close() }
                socket = null
                output = null
                _state.value = ConnectionState.Failed(e.message ?: "Connection failed")
                throw e
            }
        }

    /**
     * Returns the device token on success.
     *
     * If the first attempt times out or the connection drops, reconnect
     * once and resend the same code: the laptop remembers a just-paired
     * code+phone for 60 seconds and returns the same token, so a lost
     * pair_ok can never strand the user.
     */
    suspend fun pair(code: String): String {
        try {
            return pairOnce(code)
        } catch (e: Exception) {
            // Only a lost answer is retried; a clear laptop error
            // (wrong/expired code, busy) is shown to the user as-is.
            val lostAnswer = e is ConnectionClosedException ||
                e.message?.contains("did not answer") == true
            val ip = lastIp
            if (!lostAnswer || ip == null) throw e
            connect(ip, helloInfo?.fingerprint)
            return pairOnce(code)
        }
    }

    private suspend fun pairOnce(code: String): String {
        val box = mailbox
            ?: throw ConnectionClosedException("Not connected to the laptop")
        sendOrThrow(Protocol.pair(code, phoneName))
        val reply = box.await(setOf("pair_ok", "error"), 10000)
            ?: throw IllegalStateException("Laptop did not answer the pairing code")
        if (reply.optString("t") == "error") {
            throw IllegalStateException(
                reply.optString("message", "Pairing failed"),
            )
        }
        markConnected()
        return reply.optString("token")
    }

    suspend fun auth(token: String) {
        val box = mailbox
            ?: throw ConnectionClosedException("Not connected to the laptop")
        sendOrThrow(Protocol.auth(token, phoneName))
        val reply = box.await(setOf("auth_ok", "error"), 10000)
            ?: throw IllegalStateException("Laptop did not answer")
        if (reply.optString("t") == "error") {
            throw IllegalStateException(
                reply.optString("message", "Saved pairing was rejected"),
            )
        }
        val screen = reply.optJSONObject("screen")
        helloInfo?.let { info ->
            val updated = info.copy(
                screenWidth = screen?.optInt("w", info.screenWidth) ?: info.screenWidth,
                screenHeight = screen?.optInt("h", info.screenHeight) ?: info.screenHeight,
                session = reply.optString("session", info.session),
            )
            helloInfo = updated
        }
        markConnected()
    }

    private fun markConnected() {
        helloInfo?.let { _state.value = ConnectionState.Connected(it) }
        pingJob?.cancel()
        pingJob = scope.launch(Dispatchers.IO) {
            while (isActive) {
                delay(10000)
                runCatching { send(Protocol.ping(System.currentTimeMillis())) }
            }
        }
    }

    fun disconnect() {
        disconnectInternal(sendBye = true)
        _state.value = ConnectionState.Disconnected
        _frame.value = null
    }

    private fun disconnectInternal(sendBye: Boolean) {
        pingJob?.cancel()
        if (sendBye) runCatching { send(Protocol.bye()) }
        mailbox?.close("Connection to the laptop ended")
        mailbox = null
        writeQueue?.close()
        writeQueue = null
        writerJob?.cancel()
        readerJob?.cancel()
        runCatching { socket?.close() }
        socket = null
        output = null
        closeIncoming(delete = true)
        _transfer.value = null
    }

    // ---- Sending -----------------------------------------------------------

    /** Queues a frame for the IO writer thread; safe from any thread. */
    fun send(message: JSONObject) {
        writeQueue?.trySend(Protocol.encodeJson(message))
    }

    /**
     * Like [send] but fails loudly when there is no live connection,
     * so pairing never waits 10 seconds on a dead socket.
     */
    fun sendOrThrow(message: JSONObject) {
        val queue = writeQueue
            ?: throw ConnectionClosedException("Not connected to the laptop")
        if (queue.trySend(Protocol.encodeJson(message)).isFailure) {
            throw ConnectionClosedException("Connection to the laptop ended")
        }
    }

    private fun startWriter(sslSocket: SSLSocket) {
        writerJob?.cancel()
        val queue = Channel<ByteArray>(Channel.UNLIMITED)
        writeQueue = queue
        writerJob = scope.launch(Dispatchers.IO) {
            try {
                for (bytes in queue) {
                    val out = sslSocket.outputStream
                    out.write(bytes)
                    out.flush()
                }
            } catch (e: Exception) {
                if (socket === sslSocket) {
                    mailbox?.close("Connection to the laptop ended")
                    runCatching { sslSocket.close() }
                }
            }
        }
    }

    fun startStream(quality: Int, fps: Int, scale: Double) =
        send(Protocol.stream(true, quality, fps, scale))

    fun stopStream() = send(Protocol.stream(false, 70, 15, 0.75))

    suspend fun sendFile(name: String, size: Long, openStream: () -> java.io.InputStream?) {
        if (size > Protocol.MAX_FILE_BYTES) {
            throw IllegalArgumentException("File is larger than 200 MiB")
        }
        val id = UUID.randomUUID().toString()
        withContext(Dispatchers.IO) {
            val input = openStream() ?: throw IllegalStateException("Could not open the file")
            send(Protocol.fileBegin(id, name, size))
            var sent = 0L
            _transfer.value = TransferProgress(name, 0, size, uploading = true)
            input.use { stream ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    val queue = writeQueue
                        ?: throw IllegalStateException("Disconnected")
                    val frame = Protocol.encodeData(buffer, 0, read)
                    if (queue.trySend(frame).isFailure) {
                        throw IllegalStateException("Disconnected")
                    }
                    sent += read
                    _transfer.value = TransferProgress(name, sent, size, uploading = true)
                }
            }
            send(Protocol.fileEnd(id))
        }
    }

    // ---- Receiving ---------------------------------------------------------

    private fun startReader(sslSocket: SSLSocket) {
        readerJob?.cancel()
        readerJob = scope.launch(Dispatchers.IO) {
            val decoder = Protocol.Decoder()
            val input = BufferedInputStream(sslSocket.inputStream, 64 * 1024)
            val buffer = ByteArray(64 * 1024)
            try {
                while (isActive) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    for (frame in decoder.feed(buffer, 0, read)) {
                        handleFrame(frame)
                    }
                }
            } catch (e: Exception) {
                // Socket closed or protocol error: fall through to cleanup.
            } finally {
                if (socket === sslSocket) {
                    val wasConnected = _state.value is ConnectionState.Connected
                    mailbox?.close("Connection to the laptop ended")
                    writeQueue?.close()
                    socket = null
                    output = null
                    pingJob?.cancel()
                    closeIncoming(delete = true)
                    _transfer.value = null
                    if (wasConnected) {
                        _state.value = ConnectionState.Failed("Connection to the laptop ended")
                    } else if (_state.value !is ConnectionState.Failed) {
                        _state.value = ConnectionState.Disconnected
                    }
                }
            }
        }
    }

    private fun handleFrame(frame: Protocol.Frame) {
        when (frame) {
            is Protocol.Frame.Video -> {
                val bitmap = BitmapFactory.decodeByteArray(frame.jpeg, 0, frame.jpeg.size)
                if (bitmap != null) _frame.value = bitmap
            }
            is Protocol.Frame.Data -> writeIncoming(frame.bytes)
            is Protocol.Frame.Json -> {
                val message = frame.message
                when (message.optString("t")) {
                    "file_begin" -> beginIncoming(message)
                    "file_end" -> finishIncoming()
                    "kicked" -> {
                        mailbox?.offer(message)
                        _messages.tryEmit(message)
                        scope.launch(Dispatchers.IO) {
                            disconnectInternal(sendBye = false)
                            _state.value = ConnectionState.Failed(
                                message.optString("reason", "Disconnected from the laptop"),
                            )
                            _frame.value = null
                        }
                    }
                    else -> {
                        mailbox?.offer(message)
                        _messages.tryEmit(message)
                    }
                }
            }
        }
    }

    private fun downloadDir(): File {
        val base = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            ?: context.filesDir
        return File(base, "MintLink").apply { mkdirs() }
    }

    private fun beginIncoming(message: JSONObject) {
        closeIncoming(delete = true)
        val rawName = message.optString("name", "file")
            .substringAfterLast('/').substringAfterLast('\\')
            .ifBlank { "file" }
        incomingName = rawName
        incomingSize = message.optLong("size", 0)
        incomingReceived = 0
        var target = File(downloadDir(), rawName)
        var counter = 1
        while (target.exists()) {
            val dot = rawName.lastIndexOf('.')
            val renamed = if (dot > 0) {
                rawName.substring(0, dot) + " ($counter)" + rawName.substring(dot)
            } else {
                "$rawName ($counter)"
            }
            target = File(downloadDir(), renamed)
            counter++
        }
        incomingFile = target
        incomingStream = FileOutputStream(target)
        _transfer.value = TransferProgress(rawName, 0, incomingSize, uploading = false)
    }

    private fun writeIncoming(bytes: ByteArray) {
        val stream = incomingStream ?: return
        runCatching {
            stream.write(bytes)
            incomingReceived += bytes.size
            _transfer.value = TransferProgress(
                incomingName ?: "file", incomingReceived, incomingSize, uploading = false,
            )
        }
    }

    private fun finishIncoming() {
        val file = incomingFile
        val name = incomingName
        runCatching { incomingStream?.close() }
        incomingStream = null
        incomingFile = null
        incomingName = null
        _transfer.value = null
        if (file != null && name != null) {
            _messages.tryEmit(
                JSONObject()
                    .put("t", "download_saved")
                    .put("name", name)
                    .put("path", file.absolutePath),
            )
        }
    }

    private fun closeIncoming(delete: Boolean) {
        runCatching { incomingStream?.close() }
        if (delete) runCatching { incomingFile?.delete() }
        incomingStream = null
        incomingFile = null
        incomingName = null
    }
}
