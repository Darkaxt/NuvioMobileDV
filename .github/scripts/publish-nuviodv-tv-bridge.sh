#!/usr/bin/env bash
# Boxes up to 1.1.1-nuviodv.3 cannot read a tag like tv-v1.1.1.4. The first release with four numbers is
# therefore also published under the old form of its tag, with the same files. The new app reads both as one version.
# Run in the folder with the release files, before the new release is created: a second run then repeats nothing.
# Once the owner's TV box runs a version with four numbers, delete this script, its test and its workflow step.
set -euo pipefail

if [[ ! "${VERSION}" =~ ^([0-9]+\.[0-9]+\.[0-9]+)\.([1-9][0-9]*)$ ]]; then
  echo "Not a TV version with four numbers: ${VERSION}" >&2
  exit 1
fi
old_version="${BASH_REMATCH[1]}-nuviodv.${BASH_REMATCH[2]}"
bridge_tag="tv-v${old_version}"

tags="$(gh api --paginate "repos/${GITHUB_REPOSITORY}/releases?per_page=100" --jq '.[].tag_name')"
if grep -Eq '^tv-v[0-9]+\.[0-9]+\.[0-9]+\.[0-9]+$' <<< "${tags}"; then
  echo "A release with four numbers exists; no bridge needed."
  exit 0
fi
if grep -Fxq "${bridge_tag}" <<< "${tags}"; then
  echo "The bridge ${bridge_tag} exists already."
  exit 0
fi

# The title must not be a bare version: the phone app reads the titles of this list too.
gh release create "${bridge_tag}" -R "${GITHUB_REPOSITORY}" --target "${GITHUB_SHA}" \
  --title "NuvioDV TV ${old_version} (for older installs)" --latest=false \
  --notes "The same app as tv-v${VERSION}, for the in-app updater of installs that only read the old version form." \
  "NuvioDV-TV-${VERSION}-armeabi-v7a.apk" SHA256SUMS
