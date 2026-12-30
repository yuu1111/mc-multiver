"""Extract unreviewed rename hints from a saved NeoForge primer (HTML or plain text)."""
import argparse
from html.parser import HTMLParser
from pathlib import Path
import re

if __package__:
    from .candidates import classes
else:
    from candidates import classes


class ListItems(HTMLParser):
    def __init__(self):
        super().__init__()
        self.stack = []
        self.items = []

    def handle_starttag(self, tag, attrs):
        if tag == "li":
            self.stack.append([])

    def handle_data(self, data):
        if self.stack:
            self.stack[-1].append(data)

    def handle_endtag(self, tag):
        if tag == "li" and self.stack:
            self.items.append("".join(self.stack.pop()))


def extract(text, old, new):
    parser = ListItems()
    parser.feed(text)
    parser.close()
    owners = {}
    for name in old:
        if name.startswith("net.minecraft."):
            owners.setdefault(name.rpartition(".")[2], []).append(name)
    for line in parser.items or text.splitlines():
        item = line.strip().removeprefix("- ").removeprefix("* ").replace("`", "")
        match = re.fullmatch(r"([\w.$]+)(#\w+)?\s+(?:->|→)\s+(\w+)", item.strip())
        if not match:
            continue
        source, member, after = match.groups()
        names = [source] if source in old else owners.get(source, [])
        if len(names) != 1:
            continue
        owner = names[0]
        if member and owner in new:
            yield owner + member, after
        elif not member and owner not in new:
            target = owner.rpartition(".")[0] + "." + after
            if target in new and target not in old:
                yield owner, target


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("old_jar")
    parser.add_argument("new_jar")
    parser.add_argument("since")
    parser.add_argument("primer", type=Path)
    args = parser.parse_args()
    text = args.primer.read_text(encoding="utf-8-sig")
    for before, after in sorted(set(extract(text, classes(args.old_jar), classes(args.new_jar)))):
        print(args.since, before, after)


if __name__ == "__main__":
    main()
