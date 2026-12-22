#!/usr/bin/env bash
# Publie la version inscrite dans app/build.gradle.kts : vérifie, compile, signe, puis, après confirmation,
# envoie les commits et le tag et crée la version sur GitHub. Ne crée jamais de commit.
# Usage : ./publier.sh [--pre]     (--pre : la marquer comme préversion)
set -euo pipefail
cd "$(dirname "$(readlink -f "$0")")"

CLE=${FAUFIL_CLE:-$HOME/faufil-cle/faufil.jks}
export ANDROID_HOME=${ANDROID_HOME:-$HOME/android-sdk}
SDK=$ANDROID_HOME
export JAVA_HOME=${JAVA_HOME:-/usr/lib/jvm/java-21-openjdk-amd64}
# Certificat des versions déjà publiées : signé autrement, Android refuserait la mise à jour.
EMPREINTE=37206fa3d7c1f7c57257f87bb5ebc30bd9040fce40bd89f50297d7679ab5de8f

non() { echo "✗ $*" >&2; exit 1; }
etape() { echo; echo "── $*"; }

pre=()
case "${1:-}" in
    "") ;;
    --pre) pre=(--prerelease) ;;
    *) non "Option inconnue : $1 (seule --pre existe)" ;;
esac

lire() { sed -nE "s/^ *$1 = \"?([^\"]+)\"?$/\1/p" app/build.gradle.kts; }
version=$(lire versionName)
code=$(lire versionCode)
tag=v$version
notes=fastlane/metadata/android/fr-FR/changelogs/$code.txt

etape "Vérifications pour Faufil $version ($code)"
[ -n "$version" ] && [ -n "$code" ] || non "Version introuvable dans app/build.gradle.kts"
command -v gh >/dev/null || non "GitHub CLI (gh) manque : voir https://cli.github.com"
gh auth status >/dev/null 2>&1 || non "GitHub CLI n'est pas connecté : gh auth login"
[ -f "$CLE" ] || non "Clé introuvable : $CLE"
outils=$(find "$SDK/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -1)
[ -x "$outils/apksigner" ] || non "apksigner introuvable dans $SDK/build-tools"
[ "$(git branch --show-current)" = main ] || non "Place-toi d'abord sur la branche main"
[ -z "$(git status --porcelain)" ] || { git status --short; non "Il reste des changements à commiter"; }
for langue in fr-FR en-US; do
    [ -s "fastlane/metadata/android/$langue/changelogs/$code.txt" ] || non "Notes manquantes : fastlane/metadata/android/$langue/changelogs/$code.txt"
done
git fetch --quiet --tags origin
git merge-base --is-ancestor origin/main HEAD || non "GitHub contient des commits absents d'ici : git pull"
if gh release view "$tag" >/dev/null 2>&1; then non "$tag est déjà publiée : augmente versionCode et versionName"; fi
# Un tag déjà posé sur ce commit vient d'un essai interrompu : on reprend.
if git rev-parse -q --verify "refs/tags/$tag" >/dev/null; then
    [ "$(git rev-parse "$tag^{commit}")" = "$(git rev-parse HEAD)" ] || non "Le tag $tag désigne un autre commit : augmente versionCode et versionName"
fi
for ancien in $(git tag --list 'v*'); do
    [ "$ancien" = "$tag" ] && continue
    c=$(git show "$ancien:app/build.gradle.kts" | sed -nE 's/^ *versionCode = ([0-9]+)$/\1/p')
    [ "$code" -gt "${c:-0}" ] || non "versionCode ($code) doit dépasser celui de $ancien ($c)"
done
echo "✓ Tout est en ordre"

etape "Tests et compilation"
./gradlew --console=plain -q testDebugUnitTest lintRelease assembleRelease

etape "Signature (mot de passe de ta clé)"
dossier=app/build/publication
if command -v cmd.exe >/dev/null && profil=$(cd /mnt/c && cmd.exe /c 'echo %USERPROFILE%' 2>/dev/null | tr -d '\r') &&
    windows=$(wslpath "$profil" 2>/dev/null) && [ -d "$windows/Downloads" ]; then dossier=$windows/Downloads; fi
mkdir -p "$dossier"
apk=$dossier/Faufil-$version.apk
"$outils/apksigner" sign --v4-signing-enabled false --ks "$CLE" --out "$apk" app/build/outputs/apk/release/app-release-unsigned.apk
certificats=$("$outils/apksigner" verify --print-certs "$apk")
grep -q "SHA-256 digest: $EMPREINTE" <<<"$certificats" || { rm -f "$apk"; non "Ce n'est pas la clé des versions précédentes"; }
somme=$(sha256sum "$apk" | cut -d' ' -f1)
echo "✓ $apk"

etape "À toi"
echo "Installe cet APK sur ton téléphone, par-dessus l'ancienne version, et vérifie que tes patrons sont là."
read -rp "Publier Faufil $version sur GitHub ? [o/N] " reponse || reponse=
[[ $reponse =~ ^[oOyY]$ ]] || { echo "Rien n'a été publié. Relance ./publier.sh quand tu veux."; exit 0; }
[ "$(sha256sum "$apk" | cut -d' ' -f1)" = "$somme" ] || non "L'APK a changé depuis sa signature"

etape "Publication"
git rev-parse -q --verify "refs/tags/$tag" >/dev/null || git tag -a "$tag" -m "Faufil $version"
git push --atomic origin main "$tag"
gh release create "$tag" "$apk" --verify-tag --title "Faufil $version" "${pre[@]}" --notes-file - <<FIN
$(cat "$notes")

**Mise à jour :** installez \`Faufil-$version.apk\` par-dessus l'ancienne version, sans la désinstaller. Vos patrons sont conservés.

SHA-256 : \`$somme\`
FIN
echo "✓ Faufil $version est en ligne"
