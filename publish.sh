#!/usr/bin/env bash
# Publishes the current version of every module to the private Maven repository on Cloudflare R2.
# Pull the bucket into staging, deploy into staging, prune, sync back.
#
#   DRY_RUN=1 ./publish.sh     builds and reports, changes nothing remote
#
# Settings (environment): KEEP_RELEASES (5), KEEP_SNAPSHOT_BUILDS (3), MAX_DELETE (300), MVN_ARGS (-DskipTests),
# DEPLOY_ENV (~/.config/renaissance/deploy.env), DEPLOY_REMOTE (an rclone path to use instead of the bucket: for testing).
set -euo pipefail
cd "$(dirname "$0")"

KEEP_RELEASES="${KEEP_RELEASES:-5}"
KEEP_SNAPSHOT_BUILDS="${KEEP_SNAPSHOT_BUILDS:-3}"
MAX_DELETE="${MAX_DELETE:-300}"   # sync aborts if it would delete more files than this
DRY_RUN="${DRY_RUN:-0}"           # DRY_RUN=1 builds and reports, but changes nothing remote
MVN_ARGS="${MVN_ARGS:--DskipTests}"

command -v rclone >/dev/null || { echo "rclone is not installed" >&2; exit 1; }
command -v python3 >/dev/null || { echo "python3 is not installed" >&2; exit 1; }

rc() { rclone "$@"; }   # replaced below when the real bucket is used
if [ -n "${DEPLOY_REMOTE:-}" ]; then
  REMOTE="$DEPLOY_REMOTE"
else
  ENV_FILE="${DEPLOY_ENV:-$HOME/.config/renaissance/deploy.env}"
  [ -f "$ENV_FILE" ] || { echo "missing $ENV_FILE" >&2; exit 1; }
  # shellcheck disable=SC1090
  source "$ENV_FILE"
  : "${R2_ACCOUNT_ID:?}" "${R2_ACCESS_KEY_ID:?}" "${R2_SECRET_ACCESS_KEY:?}" "${R2_BUCKET:?}"

  # rclone remote "r2", configured entirely from the environment of the rclone process alone: Maven, which runs in
  # between, must never inherit a key that can overwrite the repository.
  rc() {
    RCLONE_CONFIG_R2_TYPE=s3 \
      RCLONE_CONFIG_R2_PROVIDER=Cloudflare \
      RCLONE_CONFIG_R2_ACCESS_KEY_ID="$R2_ACCESS_KEY_ID" \
      RCLONE_CONFIG_R2_SECRET_ACCESS_KEY="$R2_SECRET_ACCESS_KEY" \
      RCLONE_CONFIG_R2_ENDPOINT="https://${R2_ACCOUNT_ID}.r2.cloudflarestorage.com" \
      RCLONE_CONFIG_R2_REGION=auto \
      RCLONE_CONFIG_R2_NO_CHECK_BUCKET=true \
      rclone "$@"
  }
  REMOTE="r2:${R2_BUCKET}"
fi

# Staging lives outside target/, because "mvn clean" would delete it.
STAGING="$(mktemp -d)"
trap 'rm -rf "$STAGING"' EXIT

# Read straight from pom.xml: asking Maven would first resolve the BOM this very release is about to publish, which does not exist yet.
pom() {
  python3 - "$1" <<'PY'
import sys
import xml.etree.ElementTree as ET
ns = {"m": "http://maven.apache.org/POM/4.0.0"}
root = ET.parse("pom.xml").getroot()
name = {"project.version": "version", "project.groupId": "groupId"}[sys.argv[1]]
print(root.find(f"m:{name}", ns).text.strip())
PY
}

echo "==> pulling current repository"
rc copy "$REMOTE" "$STAGING"

VERSION="$(pom project.version)"
GROUP_DIR="$STAGING/$(pom project.groupId | tr . /)"

# Guard 1, fast: refuse a release version that already exists for any artifact in the group.
if [[ "$VERSION" != *-SNAPSHOT ]]; then
  FOUND="$(find "$GROUP_DIR" -type d -name "$VERSION" -print -quit 2>/dev/null || true)"
  if [ -n "$FOUND" ]; then
    echo "release $VERSION is already published, bump the version" >&2
    exit 1
  fi
fi

# Hashes of every published release file (snapshots and metadata change by design).
fingerprint() {
  (cd "$STAGING" && find . -type f ! -name 'maven-metadata.xml*' ! -path '*-SNAPSHOT/*' -print0 \
    | xargs -0 -r shasum | sort)
}
BEFORE="$(fingerprint)"

echo "==> building and deploying $VERSION into staging"
# shellcheck disable=SC2086
mvn -B -ntp clean deploy $MVN_ARGS \
  -Dgpg.skip=true \
  -Dmaven.install.skip=true \
  -DaltDeploymentRepository="staging::file://${STAGING}"

# Guard 2, thorough: nothing already published may have changed. New files are fine.
AFTER="$(fingerprint)"
if [ -n "$(comm -23 <(echo "$BEFORE") <(echo "$AFTER"))" ]; then
  echo "refusing: this deploy would change release files that are already published" >&2
  exit 1
fi

echo "==> pruning"
python3 scripts/prune_maven_repo.py "$STAGING" "$KEEP_RELEASES" "$KEEP_SNAPSHOT_BUILDS" "$DRY_RUN"

echo "==> syncing to $REMOTE"
SYNC_FLAGS=(--max-delete "$MAX_DELETE" --stats-one-line)
if [ "$DRY_RUN" = "1" ]; then SYNC_FLAGS+=(--dry-run); fi
rc sync "$STAGING" "$REMOTE" "${SYNC_FLAGS[@]}"

if [ "$DRY_RUN" != "1" ]; then
  rc check "$STAGING" "$REMOTE" --one-way --size-only
fi
echo "==> done"
