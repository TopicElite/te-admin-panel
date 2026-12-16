"""MkDocs hook: links from a page to files outside docs/ point to the file in the repository.

In the repository a page links to `../deploy/docker-compose.yml`, which GitHub shows fine. On the
website that file does not exist, so the link is rewritten to the same file on GitHub. Links to other
pages (`servers.md`, or `../servers.md` from a page in docs/handbook/) and anchors stay untouched.
"""
import posixpath
import re

RELATIVE_LINK = re.compile(r"\]\(((?:\.\./)+[^)#\s]+)(#[^)\s]*)?\)")


def on_page_markdown(markdown, page, config, files):
    base = config["repo_url"].rstrip("/") + "/blob/main/"
    folder = posixpath.dirname(page.file.src_uri)

    def to_repo(match):
        path, anchor = match.group(1), match.group(2) or ""
        # Path relative to docs/; leaving docs/ makes it start with "../".
        inside_docs = posixpath.normpath(posixpath.join(folder, path))
        if not inside_docs.startswith("../"):
            return match.group(0)
        return f"]({base}{inside_docs[3:]}{anchor})"

    return RELATIVE_LINK.sub(to_repo, markdown)
