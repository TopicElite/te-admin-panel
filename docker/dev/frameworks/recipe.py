#!/usr/bin/env python3
"""Sets up a FiveM test server from an official txAdmin recipe with fixed versions.

Development tool for docker/dev/compose.yml (profiles qbcore and qbox), see docs/development.md.

    recipe.py run <pins>    run the pinned recipe into /config, SQL into /initdb, then copy the panel's
                            resources (te_bridge, te_staff from /src) and write te.cfg
    recipe.py pin <pins>    maintainer tool: print the pins file again with every ref resolved to what
                            the official repositories have now (needs git; run it on the host)

A pins file names the recipe (repository, commit, file) and fixes every version the recipe leaves open:

    recipe   https://github.com/qbcore-fivem/txAdminRecipe  <commit>  qbcore.yaml
    github   https://github.com/qbcore-fivem/qb-core        <commit>     # download_github, any ref
    latest   https://github.com/overextended/ox_lib         <tag>        # releases/latest/download/…
    add      release  [standalone]  https://github.com/overextended/ox_lib  <tag>  ox_lib.zip

`add` lines are resources the panel tests need on top of the recipe. A download the pins do not fix
stops the run: nothing is ever taken from a moving branch.

The recipe tasks are the ones txAdmin knows (docs/recipe.md in the txAdmin repository); the database
tasks only collect the SQL files, the MariaDB container imports them on its first start.
"""
import hashlib
import io
import os
import re
import shutil
import subprocess
import sys
import tarfile
import time
import urllib.request
import zipfile

CONFIG = os.environ.get("RECIPE_CONFIG_DIR", "/config")
INITDB = os.environ.get("RECIPE_INITDB_DIR", "/initdb")
SOURCES = os.environ.get("RECIPE_SOURCES_DIR", "/src")
MARKER = ".te-recipe"
SHA = re.compile(r"^[0-9a-f]{40}$")


def log(message, *args):
    print("[recipe] " + (message % args if args else message), flush=True)


def fail(message, *args):
    log("ERROR: " + message, *args)
    sys.exit(1)


# --- pins ------------------------------------------------------------------------------------------

def repo_key(url):
    """https://github.com/Owner/Repo(.git)(/) -> owner/repo (GitHub names ignore case)."""
    m = re.match(r"^https://github\.com/([^/]+)/([^/#?]+?)(?:\.git)?/?$", url.strip())
    if not m:
        fail("not a GitHub repository URL: %s", url)
    return (m.group(1) + "/" + m.group(2)).lower()


def read_pins(path):
    pins = {"recipe": None, "github": {}, "latest": {}, "add": [], "lines": []}
    with open(path, encoding="utf-8") as f:
        for raw in f:
            pins["lines"].append(raw.rstrip("\n"))
            line = raw.split("#", 1)[0].strip()
            if not line:
                continue
            parts = line.split()
            kind = parts[0]
            if kind == "recipe" and len(parts) == 4:
                pins["recipe"] = (parts[1], parts[2], parts[3])
            elif kind in ("github", "latest") and len(parts) == 3:
                pins[kind][repo_key(parts[1])] = parts[2]
            elif kind == "add" and len(parts) >= 5:
                pins["add"].append(parts[1:])
            else:
                fail("cannot read pins line: %s", raw.strip())
    if not pins["recipe"]:
        fail("%s names no recipe", path)
    return pins


# --- recipe file (the small YAML subset txAdmin recipes use) ----------------------------------------

def unquote(value):
    value = value.strip()
    if len(value) >= 2 and value[0] == value[-1] and value[0] in "\"'":
        return value[1:-1]
    return value


def strip_comment(line):
    m = re.search(r"\s#", line)
    return line[:m.start()] if m else line


def parse_recipe(text):
    tasks, current, in_tasks = [], None, False
    for raw in text.splitlines():
        line = strip_comment(raw).rstrip()
        if not line.strip() or line.lstrip().startswith("#"):
            continue
        if not line.startswith(" ") and not line.startswith("-"):
            in_tasks = line.startswith("tasks:")
            continue
        if not in_tasks:
            continue
        stripped = line.strip()
        if stripped.startswith("- "):
            current = {}
            tasks.append(current)
            stripped = stripped[2:]
        if current is None or ":" not in stripped:
            fail("cannot read recipe line: %s", raw)
        key, value = stripped.split(":", 1)
        current[key.strip()] = unquote(value)
    return tasks


# --- downloads -------------------------------------------------------------------------------------

def fetch(url):
    for attempt in range(1, 6):
        try:
            req = urllib.request.Request(url, headers={"User-Agent": "te-admin-panel-dev-recipe"})
            with urllib.request.urlopen(req, timeout=120) as resp:
                return resp.read()
        except Exception as e:  # every network error gets the same retry
            if attempt == 5:
                fail("download failed: %s (%s)", url, e)
            log("retry %d for %s (%s)", attempt, url, e)
            time.sleep(attempt * 5)


def pinned_url(url, pins):
    """Returns the URL with a fixed version or stops when the pins do not fix it."""
    m = re.match(r"^https://github\.com/([^/]+/[^/]+)/releases/latest/download/(.+)$", url)
    if m:
        tag = pins["latest"].get(m.group(1).lower())
        if not tag:
            fail("no 'latest' pin for %s", url)
        return "https://github.com/%s/releases/download/%s/%s" % (m.group(1), tag, m.group(2))
    if re.match(r"^https://github\.com/[^/]+/[^/]+/releases/download/[^/]+/", url):
        return url  # a release tag the recipe already names
    m = re.match(r"^https://raw\.githubusercontent\.com/([^/]+/[^/]+)/([^/]+)/(.+)$", url)
    if m:
        ref = m.group(2) if SHA.match(m.group(2)) else pins["github"].get(m.group(1).lower())
        if not ref:
            fail("no 'github' pin for %s", url)
        return "https://raw.githubusercontent.com/%s/%s/%s" % (m.group(1), ref, m.group(3))
    fail("download without a fixed version: %s", url)


def download_github(src, subpath, dest, pins):
    key = repo_key(src)
    ref = pins["github"].get(key)
    if not ref:
        fail("no 'github' pin for %s", src)
    data = fetch("https://codeload.github.com/%s/tar.gz/%s" % (key, ref))
    prefix = (subpath.strip("/") + "/") if subpath else ""
    os.makedirs(dest, exist_ok=True)
    with tarfile.open(fileobj=io.BytesIO(data), mode="r:gz") as tar:
        for member in tar.getmembers():
            parts = member.name.split("/", 1)
            if len(parts) < 2 or not parts[1].startswith(prefix):
                continue
            rel = parts[1][len(prefix):]
            if not rel:
                continue
            target = safe_join(dest, rel)
            if member.isdir():
                os.makedirs(target, exist_ok=True)
            elif member.isfile():
                os.makedirs(os.path.dirname(target), exist_ok=True)
                with tar.extractfile(member) as fsrc, open(target, "wb") as fdst:
                    shutil.copyfileobj(fsrc, fdst)
            # links are skipped: recipes do not need them and they could point outside dest


def safe_join(base, rel):
    target = os.path.normpath(os.path.join(base, rel))
    if not target.startswith(os.path.normpath(base) + os.sep) and target != os.path.normpath(base):
        fail("path leaves its folder: %s", rel)
    return target


def unzip(src, dest):
    os.makedirs(dest, exist_ok=True)
    with zipfile.ZipFile(src) as z:
        for info in z.infolist():
            target = safe_join(dest, info.filename)
            if info.is_dir():
                os.makedirs(target, exist_ok=True)
            else:
                os.makedirs(os.path.dirname(target), exist_ok=True)
                with z.open(info) as fsrc, open(target, "wb") as fdst:
                    shutil.copyfileobj(fsrc, fdst)


# --- run -------------------------------------------------------------------------------------------

def local(path):
    return safe_join(CONFIG, path)


def run_tasks(tasks, pins):
    sql_count = 0
    for number, task in enumerate(tasks, 1):
        action = task.get("action")
        log("%d/%d %s %s", number, len(tasks), action,
            task.get("src") or task.get("url") or task.get("file") or task.get("path") or "")
        if action == "download_github":
            download_github(task["src"], task.get("subpath"), local(task["dest"]), pins)
        elif action == "download_file":
            target = local(task["path"])
            os.makedirs(os.path.dirname(target), exist_ok=True)
            with open(target, "wb") as f:
                f.write(fetch(pinned_url(task["url"], pins)))
        elif action == "unzip":
            unzip(local(task["src"]), local(task["dest"]))
        elif action == "move_path":
            target = local(task["dest"])
            if os.path.exists(target):
                remove(target)
            os.makedirs(os.path.dirname(target), exist_ok=True)
            shutil.move(local(task["src"]), target)
        elif action == "copy_path":
            src, target = local(task["src"]), local(task["dest"])
            os.makedirs(os.path.dirname(target), exist_ok=True)
            if os.path.isdir(src):
                shutil.copytree(src, target, dirs_exist_ok=True)
            else:
                shutil.copy2(src, target)
        elif action == "remove_path":
            remove(local(task["path"]))
        elif action == "query_database":
            sql_count += 1
            shutil.copy2(local(task["file"]), os.path.join(INITDB, "%02d-recipe.sql" % sql_count))
        elif action in ("connect_database", "waste_time"):
            pass
        else:
            fail("unknown recipe action: %s", action)


def run_additions(pins):
    for add in pins["add"]:
        kind = add[0]
        if kind == "release" and len(add) == 5:
            folder, repo, tag, asset = add[1], add[2], add[3], add[4]
            zip_path = local("tmp-add.zip")
            with open(zip_path, "wb") as f:
                f.write(fetch("https://github.com/%s/releases/download/%s/%s" % (repo_key(repo), tag, asset)))
            unzip(zip_path, local("resources/" + folder))
            os.remove(zip_path)
            log("added %s %s", repo, tag)
        else:
            fail("unknown 'add' line: %s", " ".join(add))


def remove(path):
    if os.path.isdir(path) and not os.path.islink(path):
        shutil.rmtree(path)
    elif os.path.exists(path):
        os.remove(path)


def clear(folder):
    os.makedirs(folder, exist_ok=True)
    for name in os.listdir(folder):
        remove(os.path.join(folder, name))


def fill_server_cfg():
    """Fills the placeholders txAdmin fills in its last step. The license key stays out of the file:
    the FXServer image passes LICENSE_KEY on the command line."""
    path = local("server.cfg")
    with open(path, encoding="utf-8") as f:
        cfg = f.read()
    db = "mysql://%s:%s@%s:3306/%s?charset=utf8mb4" % (
        env("DB_USER"), env("DB_PASSWORD"), env("DB_HOST"), env("DB_NAME"))
    endpoints = 'endpoint_add_tcp "0.0.0.0:30120"\nendpoint_add_udp "0.0.0.0:30120"'
    cfg = re.sub(r'(?m)^sv_licenseKey .*\n', "", cfg)
    cfg = (cfg.replace("{{maxClients}}", "8")
              .replace("{{dbConnectionString}}", db)
              .replace("{{serverEndpoints}}", endpoints)
              .replace("{{addPrincipalsMaster}}", ""))
    left = re.findall(r"\{\{\w+\}\}", cfg)
    if left:
        fail("server.cfg still has placeholders: %s", ", ".join(sorted(set(left))))
    cfg = cfg.rstrip("\n") + "\n\n# TE Admin Panel resources (written by docker/dev/frameworks/recipe.py)\nexec te.cfg\n"
    with open(path, "w", encoding="utf-8") as f:
        f.write(cfg)


def env(name):
    value = os.environ.get(name, "")
    if not value:
        fail("environment variable %s is empty", name)
    return value


def copy_panel_resources():
    """te_bridge and te_staff from the checkout, without what the export (scripts/publish/export.sh)
    leaves out: the operator's config.lua and custom providers. te_bridge/generated/ stays as it is in the
    volume: te_bridge writes the items of the database there, and ox_inventory reads them at the next start."""
    target = local("resources/[te]")
    generated = os.path.join(target, "te_bridge", "generated")
    kept = local("tmp-te-generated")
    remove(kept)
    if os.path.isdir(generated):
        shutil.move(generated, kept)
    clear(target)
    shutil.copytree(os.path.join(SOURCES, "te_bridge"), os.path.join(target, "te_bridge"))
    bridge = os.path.join(target, "te_bridge")
    remove(os.path.join(bridge, "config.lua"))
    for name in os.listdir(os.path.join(bridge, "custom")):
        if name != "README.lua":
            remove(os.path.join(bridge, "custom", name))
    remove(generated)
    if os.path.isdir(kept):
        shutil.move(kept, generated)
    else:
        os.makedirs(generated, exist_ok=True)
    if os.path.isdir(os.path.join(SOURCES, "te_staff")):
        shutil.copytree(os.path.join(SOURCES, "te_staff"), os.path.join(target, "te_staff"))
    with open(local("te.cfg"), "w", encoding="utf-8") as f:
        f.write("\n".join([
            "# Written by docker/dev/frameworks/recipe.py on every setup run; changes are overwritten.",
            "# A local test server: stay off the public server list.",
            'sv_master1 ""',
            'set te_bridge_url "%s"' % os.environ.get("TE_BRIDGE_URL", "http://panel:8080"),
            'set te_bridge_key "%s"' % os.environ.get("TE_BRIDGE_KEY", ""),
            'set te_bridge_allowed_ips "*"',
            "ensure te_bridge",
            "add_ace resource.te_staff command.add_ace allow",
            "add_ace resource.te_staff command.remove_ace allow",
            "add_ace resource.te_staff command.add_principal allow",
            "add_ace resource.te_staff command.remove_principal allow",
            "ensure te_staff" if os.path.isdir(os.path.join(target, "te_staff")) else "",
            "",
        ]))
    log("copied te_bridge%s and wrote te.cfg", " and te_staff" if os.path.isdir(os.path.join(target, "te_staff")) else "")


def run(pins_path):
    pins = read_pins(pins_path)
    with open(pins_path, "rb") as f:
        # line endings do not count: a Windows checkout may have CRLF
        fingerprint = hashlib.sha256(f.read().replace(b"\r\n", b"\n")).hexdigest()
    marker = local(MARKER)
    done = os.path.exists(marker) and open(marker).read().strip() == fingerprint
    if done:
        log("recipe already deployed with these pins; only refreshing the panel resources")
    else:
        repo, commit, name = pins["recipe"]
        if not SHA.match(commit):
            fail("the recipe must be pinned to a commit, got %s", commit)
        log("deploying %s at %s (%s) into %s", name, commit[:12], repo, CONFIG)
        clear(CONFIG)
        clear(INITDB)
        text = fetch("https://raw.githubusercontent.com/%s/%s/%s" % (repo_key(repo), commit, name)).decode("utf-8")
        # the recipe downloads its own repository with ref main: that is the commit pinned here
        pins["github"].setdefault(repo_key(repo), commit)
        run_tasks(parse_recipe(text), pins)
        run_additions(pins)
        fill_server_cfg()
        with open(marker, "w") as f:
            f.write(fingerprint + "\n")
    copy_panel_resources()
    log("done")


# --- pin -------------------------------------------------------------------------------------------

def ls_remote(repo, ref):
    out = subprocess.run(["git", "ls-remote", repo, ref or "HEAD"], capture_output=True, text=True, check=True).stdout
    for line in out.splitlines():
        sha, name = line.split("\t")
        if name in ("HEAD", "refs/heads/" + (ref or ""), "refs/tags/" + (ref or "")):
            return sha
    fail("%s has no ref %s", repo, ref)


def latest_tag(repo):
    req = urllib.request.Request(repo.rstrip("/") + "/releases/latest", method="HEAD",
                                 headers={"User-Agent": "te-admin-panel-dev-recipe"})
    with urllib.request.urlopen(req, timeout=60) as resp:
        final = resp.geturl()
    m = re.search(r"/releases/tag/([^/]+)$", final)
    if not m:
        fail("%s has no latest release", repo)
    return m.group(1)


def pin(pins_path):
    """Prints the pins for what the recipe at its newest commit asks for; review, then save it."""
    pins = read_pins(pins_path)
    repo, _, name = pins["recipe"]
    commit = ls_remote(repo, None)
    text = fetch("https://raw.githubusercontent.com/%s/%s/%s" % (repo_key(repo), commit, name)).decode("utf-8")
    print("recipe  %s  %s  %s" % (repo, commit, name))
    seen = {repo_key(repo)}
    for task in parse_recipe(text):
        url = task.get("src") if task.get("action") == "download_github" else None
        if url and repo_key(url) not in seen:
            seen.add(repo_key(url))
            print("github  %s  %s" % (url, ls_remote(url, task.get("ref"))))
        url = task.get("url") or ""
        m = re.match(r"^(https://github\.com/[^/]+/[^/]+)/releases/latest/download/", url)
        if m and ("latest " + m.group(1).lower()) not in seen:
            seen.add("latest " + m.group(1).lower())
            print("latest  %s  %s" % (m.group(1), latest_tag(m.group(1))))
        m = re.match(r"^https://raw\.githubusercontent\.com/([^/]+)/([^/]+)/([^/]+)/", url)
        if m and not SHA.match(m.group(3)) and (m.group(1) + "/" + m.group(2)).lower() not in seen:
            seen.add((m.group(1) + "/" + m.group(2)).lower())
            gh = "https://github.com/%s/%s" % (m.group(1), m.group(2))
            print("github  %s  %s" % (gh, ls_remote(gh, m.group(3))))
    for add in pins["add"]:
        if add[0] == "release":
            print("add     release  %s  %s  %s  %s" % (add[1], add[2], latest_tag(add[2]), add[4]))


if __name__ == "__main__":
    if len(sys.argv) != 3 or sys.argv[1] not in ("run", "pin"):
        print(__doc__)
        sys.exit(2)
    (run if sys.argv[1] == "run" else pin)(sys.argv[2])
