"""MkDocs hook: one search index per language.

mkdocs-static-i18n puts the pages of every language into one search index, so a search on the
German pages also lists the English ones and the other way round. After the last language is built,
this hook splits the index: `search/search_index.json` keeps the default language, every other
language gets `<locale>/search/search_index.json` with locations relative to its own folder. The
pages of that language then point their search at their own folder: the `base` in Material's page
configuration (`__config`) loses one `../`. Material uses `base` only for the search index, search
result links and versioning (not used here); assets and the search worker are linked independently.
"""
import json
import os
import re

from mkdocs.plugins import event_priority

BASE = re.compile(r'("base":\s*")([^"]*)(")')


def _i18n(config):
    for name, plugin in config.plugins.items():
        if name == "i18n" or name.endswith("/i18n"):
            return plugin
    return None


def _shorter_base(match):
    base = match.group(2)
    if base == "..":
        base = "."
    elif base.startswith("../"):
        base = base[3:]
    return match.group(1) + base + match.group(3)


# After mkdocs-static-i18n (-100), which builds the other languages and writes the merged index.
@event_priority(-110)
def on_post_build(config):
    i18n = _i18n(config)
    # The plugin builds the other languages from inside the first build; act only once, at the end.
    if i18n is None or getattr(i18n, "building", False):
        return
    site = config["site_dir"]
    index_path = os.path.join(site, "search", "search_index.json")
    if not os.path.isfile(index_path):
        return
    with open(index_path, encoding="utf-8") as f:
        index = json.load(f)

    default, others = None, []
    for language in i18n.config.languages:
        if not language.build:
            continue
        if language.default:
            default = language.locale
        else:
            others.append(language.locale)
    if not default:
        return

    rest = list(index["docs"])
    for locale in others:
        prefix = locale + "/"
        docs = [dict(d, location=d["location"][len(prefix):]) for d in rest if d["location"].startswith(prefix)]
        rest = [d for d in rest if not d["location"].startswith(prefix)]
        folder = os.path.join(site, locale)
        os.makedirs(os.path.join(folder, "search"), exist_ok=True)
        with open(os.path.join(folder, "search", "search_index.json"), "w", encoding="utf-8") as f:
            json.dump(dict(index, config=dict(index["config"], lang=[locale]), docs=docs), f, ensure_ascii=False)
        for root, _, names in os.walk(folder):
            for name in names:
                if name.endswith(".html"):
                    path = os.path.join(root, name)
                    with open(path, encoding="utf-8") as f:
                        html = f.read()
                    html = BASE.sub(_shorter_base, html, count=1)
                    with open(path, "w", encoding="utf-8") as f:
                        f.write(html)

    with open(index_path, "w", encoding="utf-8") as f:
        json.dump(dict(index, config=dict(index["config"], lang=[default]), docs=rest), f, ensure_ascii=False)
