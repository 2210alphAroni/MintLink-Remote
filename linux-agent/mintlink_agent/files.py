"""File-transfer helpers: sanitised names, shared folders, collisions."""
import os
import re

MAX_FILE_SIZE = 200 * 1024 * 1024
_CONTROL = re.compile(r"[\x00-\x1f\x7f]")


def sanitise_filename(name) -> str:
    """Make a phone-supplied name safe to create inside one folder."""
    if not isinstance(name, str):
        name = ""
    # Drop any directory part, whichever separator was used.
    name = name.replace("\\", "/").split("/")[-1]
    name = _CONTROL.sub("", name).strip()
    name = name.lstrip(".").strip()
    if not name or name in (".", ".."):
        name = "file"
    if len(name) > 180:
        stem, dot, ext = name.rpartition(".")
        if dot and 0 < len(ext) <= 16:
            name = stem[:180 - len(ext) - 1] + "." + ext
        else:
            name = name[:180]
    return name


def is_safe_shared_name(name) -> bool:
    """Download names must be a plain file name, never a path."""
    return (isinstance(name, str) and bool(name)
            and "/" not in name and "\\" not in name
            and name not in (".", "..") and "\x00" not in name)


def collision_free_path(folder: str, name: str) -> str:
    path = os.path.join(folder, name)
    if not os.path.exists(path):
        return path
    stem, dot, ext = name.rpartition(".")
    if not dot or not stem:
        stem, ext = name, ""
    else:
        ext = "." + ext
    for i in range(1, 10000):
        candidate = os.path.join(folder, "%s (%d)%s" % (stem, i, ext))
        if not os.path.exists(candidate):
            return candidate
    raise OSError("too many files with the same name")


def list_shared(folders):
    files = []
    seen = set()
    for folder in folders:
        try:
            entries = sorted(os.listdir(folder))
        except OSError:
            continue
        for entry in entries:
            path = os.path.join(folder, entry)
            if entry in seen or not os.path.isfile(path) or entry.endswith(".part"):
                continue
            seen.add(entry)
            try:
                files.append({"name": entry, "size": os.path.getsize(path)})
            except OSError:
                continue
    return files


def find_shared(folders, name):
    """Resolve a download name inside the shared folders only, or None."""
    if not is_safe_shared_name(name):
        return None
    for folder in folders:
        path = os.path.join(folder, name)
        # Belt and braces: the resolved path must stay inside the folder.
        if os.path.dirname(os.path.abspath(path)) != os.path.abspath(folder):
            continue
        if os.path.isfile(path):
            return path
    return None
