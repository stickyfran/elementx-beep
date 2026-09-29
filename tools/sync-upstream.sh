#!/usr/bin/env bash
#
# sync-upstream.sh — Synchronize elementx-beep with Element X upstream/main
#
# Protocol and automated helper to pull upstream changes while keeping local
# Beeper patches (Beeper Bridge, Merged Contacts, AI Summary, Stickers, etc.)
# intact according to project guidelines.
#

set -euo pipefail

UPSTREAM_REMOTE="upstream"
UPSTREAM_URL="https://github.com/element-hq/element-x-android.git"
UPSTREAM_BRANCH="main"

echo "=== ElementX-Beep Upstream Sync Protocol ==="

# 1. Check working directory status
if ! git diff-index --quiet HEAD --; then
    echo "ERROR: You have uncommitted changes in your working tree."
    echo "Please stash or commit your changes before syncing with upstream."
    exit 1
fi

# 2. Check or configure upstream remote
if ! git remote get-url "$UPSTREAM_REMOTE" > /dev/null 2>&1; then
    echo "Adding upstream remote: $UPSTREAM_URL"
    git remote add "$UPSTREAM_REMOTE" "$UPSTREAM_URL"
else
    echo "Upstream remote found: $(git remote get-url $UPSTREAM_REMOTE)"
fi

# 3. Fetch latest upstream commits and tags
echo "Fetching from $UPSTREAM_REMOTE/$UPSTREAM_BRANCH..."
git fetch "$UPSTREAM_REMOTE" "$UPSTREAM_BRANCH" --tags

LATEST_UPSTREAM_COMMIT=$(git rev-parse "$UPSTREAM_REMOTE/$UPSTREAM_BRANCH")
LATEST_UPSTREAM_TAG=$(git describe --tags --abbrev=0 "$UPSTREAM_REMOTE/$UPSTREAM_BRANCH" 2>/dev/null || echo "N/A")
CURRENT_COMMIT=$(git rev-parse HEAD)

echo "Current HEAD:       $CURRENT_COMMIT"
echo "Upstream main:      $LATEST_UPSTREAM_COMMIT (latest tag: $LATEST_UPSTREAM_TAG)"

# 4. Check if already up-to-date
if git merge-base --is-ancestor "$LATEST_UPSTREAM_COMMIT" HEAD; then
    echo "SUCCESS: elementx-beep is already up-to-date with upstream/main."
    exit 0
fi

# 5. Initiate merge
echo "Starting merge of $UPSTREAM_REMOTE/$UPSTREAM_BRANCH into current branch..."
if git merge "$UPSTREAM_REMOTE/$UPSTREAM_BRANCH" --no-commit --no-ff; then
    echo "Merge completed automatically with no conflicts!"
else
    echo ""
    echo "=== Auto-resolving common upstream-generated conflicts ==="

    # Automatically resolve screenshot snapshots in favor of upstream
    if git status --porcelain | grep -q 'tests/uitests/src/test/snapshots/images/'; then
        echo "Accepting upstream UI test snapshot images..."
        git checkout --theirs tests/uitests/src/test/snapshots/images/ 2>/dev/null || true
        git add tests/uitests/src/test/snapshots/images/ 2>/dev/null || true
    fi

    # Automatically resolve generated translation files in favor of upstream
    if git status --porcelain | grep -q 'libraries/ui-strings/src/main/res/values-.*/translations.xml'; then
        echo "Accepting upstream Localazy generated translations..."
        git checkout --theirs libraries/ui-strings/src/main/res/values-*/translations.xml 2>/dev/null || true
        git add libraries/ui-strings/src/main/res/values-*/translations.xml 2>/dev/null || true
    fi

    # Automatically accept upstream for files not touched by beeper patches
    echo ""
    REMAINING_CONFLICTS=$(git status --porcelain | grep '^UU' | awk '{print $2}')
    if [ -n "$REMAINING_CONFLICTS" ]; then
        echo "The following files require manual review:"
        echo "$REMAINING_CONFLICTS"
        echo ""
        echo "Guidelines for conflict resolution:"
        echo "1. Always prioritize Element X upstream implementations when architecture/UI changed."
        echo "2. Keep Beeper Bridge hooks (features/beeperbridge/, merged contacts, stickers, AI summary)."
        echo "3. Run './gradlew compileGplayDebugKotlin' to verify resolution."
        echo "4. When done, commit with: git commit -m 'Merge Element X upstream/main ($LATEST_UPSTREAM_TAG) into main'"
        exit 1
    fi
fi

echo "All conflicts resolved or clean merge."
echo "You can now test and commit:"
echo "  ./gradlew compileGplayDebugKotlin"
echo "  git commit -m 'Merge Element X upstream/main ($LATEST_UPSTREAM_TAG) into main'"
