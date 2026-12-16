"""MkDocs hook: user guide pages of the script modules.

A script module brings its pages in script-modules/<module>/docs/handbook/ (page.md and page.de.md). The language plugin
only handles files inside docs/, so this hook copies them into docs/handbook/ for the build and removes the copies
when MkDocs shuts down; the navigation in mkdocs.yml lists them like the core pages. A navigation entry whose file
exists nowhere is dropped: the public export ships only the modules whose script has been published, and the strict
build stays green without the others (docs/modules.md).
"""
import os
import shutil

from mkdocs.plugins import event_priority

_copies = []


def _module_pages(config):
    """handbook/<file> -> absolute source path, for every module folder present."""
    base = os.path.join(os.path.dirname(config["config_file_path"]), "script-modules")
    pages = {}
    if not os.path.isdir(base):
        return pages
    for module in sorted(os.listdir(base)):
        handbook = os.path.join(base, module, "docs", "handbook")
        if os.path.isdir(handbook):
            for name in sorted(os.listdir(handbook)):
                if name.endswith(".md"):
                    pages["handbook/" + name] = os.path.join(handbook, name)
    return pages


def _prune(items, exists):
    kept = []
    for item in items:
        value = next(iter(item.values())) if isinstance(item, dict) else item
        if isinstance(value, list):
            children = _prune(value, exists)
            if children:
                kept.append({next(iter(item)): children})
        elif isinstance(value, str) and value.endswith(".md") and "://" not in value and not exists(value):
            continue
        else:
            kept.append(item)
    return kept


# Before mkdocs-static-i18n (priority 0) reads the navigation and the files.
@event_priority(100)
def on_config(config):
    docs = config["docs_dir"]
    for target, source in _module_pages(config).items():
        path = os.path.join(docs, target)
        if os.path.exists(path) and path not in _copies:
            raise ValueError(f"{target} exists in docs/ and in a script module")
        shutil.copyfile(source, path)  # again on every rebuild of `mkdocs serve`
        if path not in _copies:
            _copies.append(path)
    if config.get("nav"):
        config["nav"] = _prune(config["nav"], lambda p: os.path.exists(os.path.join(docs, p)))
    return config


def on_shutdown():
    while _copies:
        path = _copies.pop()
        if os.path.exists(path):
            os.remove(path)
