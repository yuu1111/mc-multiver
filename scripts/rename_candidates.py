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


@lru_cache(maxsize=128)
def declarations(javap, jar, owner):
    output = subprocess.check_output(
        [javap, "-s", "-p", "-classpath", jar, owner], text=True, errors="replace"
    )
    result = {}
    lines = output.splitlines()
    for declaration, descriptor in zip(lines, lines[1:]):
        if not descriptor.strip().startswith("descriptor:"):
            continue
        symbol = declaration.partition("(")[0].rstrip(";").split()[-1]
        desc = descriptor.split()[-1]
        result.setdefault(symbol, []).append((desc, "static" in declaration.split()))
    return result


def members(javap, jar, owner, name, kind):
    for desc, static in declarations(javap, jar, owner).get(name, []):
        if not kind or (kind == "method") == desc.startswith("("):
            yield desc, static


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("old_jar")
    parser.add_argument("new_jar")
    parser.add_argument("hints", help="lines: since oldFQCN[#member] newFQCN-or-member [method|field]")
    parser.add_argument("--javap", default="javap")
    args = parser.parse_args()
    old, new = classes(args.old_jar), classes(args.new_jar)
    with open(args.hints, encoding="utf-8-sig") as stream:
        hints = [s.split() for s in stream if s.strip() and not s.lstrip().startswith("#")]
    types = {}
    for row in hints:
        if len(row) not in (3, 4) or (len(row) == 4 and (row[3] not in ("method", "field") or "#" not in row[1])):
            parser.error("invalid hint: " + " ".join(row))
        _, before, after = row[:3]
        if "#" not in before and before in old - new and after in new - old:
            types[after] = before
    rejected = False
    for since, before, after, *options in hints:
        kind = options[0] if options else None
        owner, sep, name = before.partition("#")
        if not sep and types.get(after) == before:
            print(since, "type", after, "-", "-", before, sep="\t")
            continue
        if sep and owner in old and owner in new:
            previous = set(members(args.javap, args.old_jar, owner, name, kind))
            matches = []
            for desc, static in members(args.javap, args.new_jar, owner, after, kind):
                def back(match):
                    fqcn = match[1].replace("/", ".")
                    return "L" + types.get(fqcn, fqcn).replace(".", "/") + ";"
                if (re.sub("L([^;]+);", back, desc), static) in previous:
                    matches.append(desc)
            if len(matches) == 1:
                desc = matches[0]
                kind = "method" if desc.startswith("(") else "field"
                print(since, kind, owner, after, desc, name, sep="\t")
                continue
        print("No unique compatible match:", before, after, file=sys.stderr)
        rejected = True
    return int(rejected)


if __name__ == "__main__":
    sys.exit(main())
