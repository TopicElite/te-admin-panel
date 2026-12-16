#!/usr/bin/env bash
# Every public documentation page exists in English (page.md) and German (page.de.md).
#
# Public pages are the Markdown files directly in docs/ and the user guide in docs/handbook/; the other
# subfolders are private working notes or hooks and are not part of the website. Exit 1 lists every page
# that lacks its other language.
# Usage: scripts/docs/check-translations.sh  (from any folder)
set -euo pipefail

cd "$(dirname "$0")/../../docs"

missing=0
for page in *.md handbook/*.md; do
  case "$page" in
    *.de.md)
      english="${page%.de.md}.md"
      if [ ! -f "$english" ]; then
        echo "docs/$page: the English page docs/$english is missing"
        missing=1
      fi
      ;;
    *)
      german="${page%.md}.de.md"
      if [ ! -f "$german" ]; then
        echo "docs/$page: the German page docs/$german is missing"
        missing=1
      fi
      ;;
  esac
done

if [ "$missing" -ne 0 ]; then
  echo
  echo "Every page in docs/ exists in both languages. Add the missing file in the same pull request;"
  echo "if you cannot write German, copy the English text and say so in the pull request (CONTRIBUTING.md)."
  exit 1
fi
echo "All documentation pages exist in English and German."
