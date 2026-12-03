#!/usr/bin/env python3
"""Build changelog.json, the release history that Settings > About & help > Changelog reads.

The file is attached to every release. The app downloads it from
https://github.com/ahmad-maqsood/unitask/releases/latest/download/changelog.json, which is a plain
file download and so does not use up the 60 requests an hour that GitHub's API allows each
signed-out IP address. Entries use the API's own field names, so the app reads this file and the
API's release list (its fallback) with the same code (app/.../util/Changelog.kt).
"""
import argparse
import json
import sys
from datetime import datetime, timezone
from pathlib import Path

from release_notes import github_api

# As many releases as the app asks the API for in its fallback.
CHANGELOG_LIMIT = 30


def pick(release):
    return {
        "tag_name": release.get("tag_name"),
        "name": release.get("name"),
        "body": release.get("body"),
        "published_at": release.get("published_at"),
        "html_url": release.get("html_url"),
        "draft": False,
        "prerelease": bool(release.get("prerelease")),
    }


def changelog_entries(current, published):
    """The release being published, then the ones already published, newest first.

    `published` is the API's release list. Drafts, and an earlier entry for the same tag, are left out.
    """
    earlier = [
        release for release in published
        if not release.get("draft") and release.get("tag_name") != current["tag_name"]
    ]
    return [pick(release) for release in [current, *earlier][:CHANGELOG_LIMIT]]


def generate(repo, tag, name, body_file, prerelease, output):
    body = Path(body_file).read_text(encoding="utf-8")
    published = github_api(f"/repos/{repo}/releases?per_page={CHANGELOG_LIMIT}")
    current = {
        "tag_name": tag,
        "name": name,
        "body": body,
        # The release is a draft until someone publishes it, so it has no date yet: use now.
        "published_at": datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ"),
        "html_url": f"https://github.com/{repo}/releases/tag/{tag}",
        "prerelease": prerelease,
    }
    entries = changelog_entries(current, published)
    Path(output).write_text(json.dumps(entries, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(f"Wrote {len(entries)} releases to {output} (newest: {tag}).")


def self_test():
    current = {"tag_name": "v2.0.0", "name": "UniTask 2.0.0", "body": "new", "published_at": "2026-12-01T00:00:00Z",
               "html_url": "u", "prerelease": False}
    published = [
        {"tag_name": "v2.0.0", "name": "old draft of the same tag", "draft": True},
        {"tag_name": "v1.9.0", "name": "UniTask 1.9.0", "body": "b", "published_at": "2026-11-01T00:00:00Z",
         "html_url": "u1", "draft": False, "prerelease": False, "extra": "dropped"},
        {"tag_name": "v1.10.0", "name": "Hidden draft", "draft": True},
        {"tag_name": "v1.9.0-beta.1", "name": "Beta", "prerelease": True},
    ]
    entries = changelog_entries(current, published)
    if [entry["tag_name"] for entry in entries] != ["v2.0.0", "v1.9.0", "v1.9.0-beta.1"]:
        raise RuntimeError(f"Unexpected changelog entries: {entries}")
    if entries[0]["name"] != "UniTask 2.0.0" or entries[1].get("extra") is not None:
        raise RuntimeError("Changelog entries must use the new release and keep only the known fields.")
    if not entries[2]["prerelease"] or any(entry["draft"] for entry in entries):
        raise RuntimeError("Prerelease flag or draft flag is wrong.")
    many = [{"tag_name": f"v1.{i}.0"} for i in range(100)]
    if len(changelog_entries(current, many)) != CHANGELOG_LIMIT:
        raise RuntimeError("Changelog was not cut to the limit.")
    print("changelog.json self-test passed.")


def main():
    parser = argparse.ArgumentParser()
    sub = parser.add_subparsers(dest="command", required=True)
    command = sub.add_parser("generate")
    command.add_argument("--repo", required=True)
    command.add_argument("--tag", required=True)
    command.add_argument("--name", required=True)
    command.add_argument("--body-file", required=True)
    command.add_argument("--prerelease", action="store_true")
    command.add_argument("--output", required=True)
    sub.add_parser("self-test")
    args = parser.parse_args()
    try:
        if args.command == "generate":
            generate(args.repo, args.tag, args.name, args.body_file, args.prerelease, args.output)
        else:
            self_test()
    except Exception as error:  # noqa: BLE001
        print(f"::error::{error}", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
