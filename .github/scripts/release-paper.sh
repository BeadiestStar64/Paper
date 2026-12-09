#!/usr/bin/env bash
set -euo pipefail

stable_tag='^v(0|[1-9][0-9]*)[.](0|[1-9][0-9]*)[.](0|[1-9][0-9]*)$'
target_branch='refs/remotes/origin/ver/1.21.11'

first_stable_tag() {
    git tag --sort=-version:refname "$@" | awk -v pattern="$stable_tag" '$0 ~ pattern && ++matches == 1'
}

release_states() {
    gh api --paginate "repos/$GITHUB_REPOSITORY/releases?per_page=100" --jq \
        '.[] | select(.prerelease == false) | [.tag_name, .draft] | @tsv'
}

prepare() {
    test "$(git rev-parse HEAD)" = "$GITHUB_SHA"
    if ! git merge-base --is-ancestor "$GITHUB_SHA" "$target_branch"; then
        echo 'The pushed commit is no longer on ver/1.21.11.'
        return
    fi

    local releases released_tag draft tag latest major minor patch
    releases=$(release_states)
    while IFS=$'\t' read -r released_tag draft; do
        [[ $released_tag =~ $stable_tag && $draft == false ]] || continue
        if git merge-base --is-ancestor "$GITHUB_SHA" "refs/tags/$released_tag^{commit}"; then
            echo "This commit is already covered by $released_tag."
            return
        fi
    done <<< "$releases"

    tag=$(first_stable_tag --points-at "$GITHUB_SHA")
    if [[ -z $tag ]]; then
        latest=$(first_stable_tag)
        [[ -n $latest ]] || { echo 'No initial release tag found.' >&2; return 1; }
        IFS=. read -r major minor patch <<< "${latest#v}"
        tag="v$major.$minor.$((patch + 1))"
        git tag "$tag" "$GITHUB_SHA"
    fi
    echo "tag=$tag" >> "$GITHUB_OUTPUT"
}

build() {
    unset BUILD_NUMBER
    export BUILD_STARTED_AT
    BUILD_STARTED_AT=$(date -u -d "@$(git show -s --format=%ct "$GITHUB_SHA")" '+%Y-%m-%dT%H:%M:%SZ')
    git config user.name 'github-actions[bot]'
    git config user.email '41898282+github-actions[bot]@users.noreply.github.com'

    ./gradlew --stacktrace applyPatches
    ./gradlew --stacktrace :paper-api:check :paper-server:check :paper-server:createMojmapPaperclipJar

    shopt -s nullglob
    local -a jars=(paper-server/build/libs/paper-paperclip-*-mojmap.jar)
    [[ ${#jars[@]} -eq 1 ]] || { echo 'Expected exactly one Paperclip JAR.' >&2; return 1; }
    local name="paper-1.21.11-$RELEASE_TAG.jar" smoke_dir version commit
    mkdir -p "$RUNNER_TEMP/paper-release"
    cp "${jars[0]}" "$RUNNER_TEMP/paper-release/$name"
    (
        cd "$RUNNER_TEMP/paper-release"
        sha256sum "$name" > "$name.sha256"
    )

    smoke_dir=$(mktemp -d)
    mkdir "$smoke_dir/cache"
    cp paper-server/.gradle/caches/paperweight/taskCache/downloadServerJar.jar "$smoke_dir/cache/mojang_1.21.11.jar"
    version=$(cd "$smoke_dir" && java -jar "$RUNNER_TEMP/paper-release/$name" --version)
    commit=$(git rev-parse --short=7 "$GITHUB_SHA")
    printf '%s\n' "$version"
    grep -Fxq "1.21.11-$RELEASE_TAG-$commit" <<< "$version"
}

publish() {
    local tag=$RELEASE_TAG ref="refs/tags/$RELEASE_TAG" remote_refs remote_commit releases state name digest
    test "$(git rev-parse "$ref^{commit}")" = "$GITHUB_SHA"
    remote_refs=$(git ls-remote --tags origin "$ref" "$ref^{}")
    if [[ -z $remote_refs ]]; then
        gh api --method POST "repos/$GITHUB_REPOSITORY/git/refs" -f "ref=$ref" -f "sha=$GITHUB_SHA" --silent
        remote_refs=$(git ls-remote --tags origin "$ref" "$ref^{}")
    fi
    remote_commit=$(awk -v ref="$ref" '$2 == ref { tag = $1 } $2 == ref "^{}" { peeled = $1 } END { print (peeled ? peeled : tag) }' <<< "$remote_refs")
    test "$remote_commit" = "$GITHUB_SHA"

    releases=$(release_states)
    state=$(awk -F '\t' -v tag="$tag" '$1 == tag { print $2 }' <<< "$releases")
    case "$state" in
        false) echo "$tag is already published."; return ;;
        true) ;; # Resume an interrupted upload to the same draft.
        '')
            gh release create "$tag" --repo "$GITHUB_REPOSITORY" --draft --verify-tag --generate-notes \
                --title "Paper 1.21.11 セキュリティ修正版 $tag" \
                --notes 'Java 21 向けの Paperclip JAR と SHA-256 を添付しています。導入手順はリポジトリの README を参照してください。'
            ;;
        *) echo "Unexpected release state for $tag" >&2; return 1 ;;
    esac

    cd "$RUNNER_TEMP/paper-release"
    name="paper-1.21.11-$tag.jar"
    sha256sum --check "$name.sha256"
    gh release upload "$tag" "$name" "$name.sha256" --repo "$GITHUB_REPOSITORY" --clobber
    local assets
    assets=$(gh release view "$tag" --repo "$GITHUB_REPOSITORY" --json assets \
        --jq '.assets[] | select(.state == "uploaded") | [.name, .digest] | @tsv')
    for name in "$name" "$name.sha256"; do
        digest=$(sha256sum "$name" | cut -d ' ' -f 1)
        grep -Fxq "$name"$'\t'"sha256:$digest" <<< "$assets"
    done
    gh release edit "$tag" --repo "$GITHUB_REPOSITORY" --draft=false --latest
}

case "${1:-}" in
    prepare) prepare ;;
    build) build ;;
    publish) publish ;;
    *) echo 'Usage: release-paper.sh {prepare|build|publish}' >&2; exit 2 ;;
esac
