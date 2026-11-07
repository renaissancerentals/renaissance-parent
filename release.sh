#!/bin/bash

set -euo pipefail
# CONFIG: ADD bom config
BOM_MODULE="renaissance-bom"
BOM_COORDINATES="com.renaissancerentals:renaissance-bom"

# Step 1: Verify the build
echo "🛠️ Verifying build with quality profile..."
mvn -B verify -Pquality

# Step 2: Bump minor version
echo "🔢 Bumping minor version..."
CURRENT_VERSION=$(mvn help:evaluate -Dexpression=project.version -q -DforceStdout)
IFS='.' read -r MAJOR MINOR PATCH <<< "$CURRENT_VERSION"
NEW_VERSION="${MAJOR}.$((MINOR + 1)).0"

# Step 2a: Bump BOM module version
echo "📘 Bumping BOM version to $NEW_VERSION in $BOM_MODULE..."
pushd "$BOM_MODULE" > /dev/null
mvn --batch-mode versions:set -DnewVersion=$NEW_VERSION
mvn versions:commit
popd > /dev/null

# Step 2b: Update parent POM to use new BOM version
echo "🧩 Updating parent POM to use BOM version $NEW_VERSION..."
mvn --batch-mode versions:use-dep-version -Dincludes=$BOM_COORDINATES -DdepVersion=$NEW_VERSION -DforceVersion=true -DgenerateBackupPoms=false

# Step 2c: Set project version
echo "📝 Setting parent version to $NEW_VERSION..."
mvn --batch-mode versions:set -DnewVersion=$NEW_VERSION
mvn versions:commit

echo "✅ New version set: $NEW_VERSION"

# Step 3: Show what will be committed, then prompt for the commit message. Everything is staged, new files included
# (a plain "git commit -am" skips untracked files, which would push a commit that is missing new code).
echo ""
echo "📋 These changes will be committed:"
git status --short
# a secret must never ride along with "add everything"; an example file (.env.example) is fine
if git status --short -uall | grep -Eq '(^|[ /])(\.env(\.[A-Za-z0-9_.-]+)?|deploy\.env|[^ /]*\.pem|id_rsa[^ /]*)$' \
    && git status --short -uall | grep -E '(^|[ /])(\.env(\.[A-Za-z0-9_.-]+)?|deploy\.env|[^ /]*\.pem|id_rsa[^ /]*)$' | grep -Evq '\.(example|sample)$'; then
    echo "🛑 A file that looks like a secret is among them (listed above). Add it to .gitignore or remove it, then run this again."
    exit 1
fi
read -rp "✍️  Enter your commit message: " COMMIT_MSG

# Step 4: Commit and push version bump
echo "📦 Committing with message: $COMMIT_MSG"
git add -A
git commit -m "$COMMIT_MSG"
git push origin main

# Step 5: Publish to the private Maven repository (Cloudflare R2). Safe to rerun on its own (./publish.sh) if it fails after
# the commit above: it refuses a version that is already published, so remove a half-published version first.
echo "🚀 Publishing $NEW_VERSION to renaissance-maven.contentmunch.com..."
./publish.sh

echo "🎉 Release complete: $NEW_VERSION"
