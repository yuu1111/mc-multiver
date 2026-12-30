"""Verify reviewed rename hints against two JARs and emit candidate TSV on stdout."""
import argparse
import re
import subprocess
import sys
from functools import lru_cache
from zipfile import ZipFile


def classes(jar):
    with ZipFile(jar) as archive:
        return {s[:-6].replace("/", ".") for s in archive.namelist() if s.endswith(".class")}


def declarations(javap, jar, owner):
    output = subprocess.check_output(
        [javap, "-s", "-p", "-classpath", jar, owner], text=True, errors="replace"
    )
    result = {}
    lines = output.splitlines()
    for index, descriptor in enumerate(lines):
        if not index or not descriptor.strip().startswith("descriptor:"):
            continue
        declaration = lines[index - 1]
        symbol = declaration.partition("(")[0].rstrip(";").split()[-1]
        desc = descriptor.split()[-1]
        result.setdefault(symbol, []).append((desc, "static" in declaration.split()))
    return result


def read_hints(path):
    with open(path, encoding="utf-8-sig") as stream:
        hints = [s.split() for s in stream if s.strip() and not s.lstrip().startswith("#")]
    for row in hints:
        if len(row) == 3:
            continue
        if len(row) != 4 or row[3] not in ("method", "field") or "#" not in row[1]:
            raise ValueError("invalid hint: " + " ".join(row))
    return hints


def resolve_types(hints, old, new):
    removed, added = old - new, new - old
    return {after: before for _, before, after, *_ in hints
            if "#" not in before and before in removed and after in added}


def previous_descriptor(descriptor, types):
    def replace(match):
        fqcn = match[1].replace("/", ".")
        return "L" + types.get(fqcn, fqcn).replace(".", "/") + ";"

    return re.sub("L([^;]+);", replace, descriptor)


def members(entries, kind):
    for descriptor, static in entries:
        if not kind or (kind == "method") == descriptor.startswith("("):
            yield descriptor, static


def resolve_member(old_entries, new_entries, kind, types):
    previous = set(members(old_entries, kind))
    matches = [desc for desc, static in members(new_entries, kind)
               if (previous_descriptor(desc, types), static) in previous]
    return matches[0] if len(matches) == 1 else None


def candidates(old_jar, new_jar, hints, javap="javap", *, old_names=None):
    old, new = classes(old_jar), classes(new_jar)
    old_names = old_names or {}
    moved = resolve_types(hints, old, new)
    types = {**old_names, **moved}
    lookup = lru_cache(maxsize=128)(declarations)
    rows, errors = [], []
    for since, before, after, *options in hints:
        owner, sep, name = before.partition("#")
        if not sep and moved.get(after) == before:
            rows.append(f"{since}\ttype\t{after}\t-\t-\t{before}")
            continue
        previous_owner = old_names.get(owner, owner)
        if sep and previous_owner in old and owner in new:
            old_entries = lookup(javap, old_jar, previous_owner).get(name, ())
            new_entries = lookup(javap, new_jar, owner).get(after, ())
            desc = resolve_member(old_entries, new_entries, options[0] if options else None, types)
            if desc is not None:
                kind = "method" if desc.startswith("(") else "field"
                rows.append(f"{since}\t{kind}\t{owner}\t{after}\t{desc}\t{name}")
                continue
        errors.append(f"No unique compatible match: {before} {after}")
    return rows, errors


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("old_jar")
    parser.add_argument("new_jar")
    parser.add_argument("hints", help="lines: since oldFQCN[#member] newFQCN-or-member [method|field]")
    parser.add_argument("--javap", default="javap")
    args = parser.parse_args()
    try:
        hints = read_hints(args.hints)
    except ValueError as error:
        parser.error(str(error))
    rows, errors = candidates(args.old_jar, args.new_jar, hints, args.javap)
    for row in rows:
        print(row)
    for error in errors:
        print(error, file=sys.stderr)
    return int(bool(errors))


if __name__ == "__main__":
    sys.exit(main())
