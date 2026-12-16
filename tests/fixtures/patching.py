"""Test fixture for the byte-exact patch engine interface used by the installer."""
import re

HUNK_RE = re.compile(rb"^@@ -(\d+)(?:,(\d+))? \+(\d+)(?:,(\d+))? @@")


class PatchError(RuntimeError):
    pass


class FilePatch:
    def __init__(self, old, new):
        self.old, self.new = old, new
        self.hunks = []

    @property
    def path(self):
        return self.new or self.old


def _path(raw):
    value = raw.split(b"\t", 1)[0].rstrip(b"\r\n").decode("utf-8")
    return value[2:] if value[:2] in ("a/", "b/") else value


def parse_patch(data):
    lines = data.splitlines(keepends=True)
    result, index = [], 0
    while index < len(lines):
        if not (lines[index].startswith(b"--- ") and index + 1 < len(lines) and lines[index + 1].startswith(b"+++ ")):
            index += 1
            continue
        patch = FilePatch(_path(lines[index][4:]), _path(lines[index + 1][4:]))
        result.append(patch)
        index += 2
        while index < len(lines) and (match := HUNK_RE.match(lines[index])):
            old_count = int(match[2]) if match[2] is not None else 1
            new_count = int(match[4]) if match[4] is not None else 1
            old, new = [], []
            index += 1
            while index < len(lines) and (len(old) < old_count or len(new) < new_count):
                line = lines[index]
                if line[:1] == b"-":
                    old.append(line[1:])
                elif line[:1] == b"+":
                    new.append(line[1:])
                elif line[:1] == b" ":
                    old.append(line[1:])
                    new.append(line[1:])
                else:
                    raise PatchError("invalid hunk")
                index += 1
            patch.hunks.append((int(match[1]), int(match[3]), old, new))
        if not patch.hunks:
            raise PatchError("missing hunk")
    return result


def apply_file(content, patch, reverse=False):
    lines = content.splitlines(keepends=True)
    for old_start, new_start, old, new in patch.hunks:
        before, after = (new, old) if reverse else (old, new)
        pos = next((i for i in range(len(lines) - len(before) + 1) if lines[i:i + len(before)] == before), -1)
        if pos < 0:
            raise PatchError("hunk mismatch")
        lines[pos:pos + len(before)] = after
    return b"".join(lines)
