#!/usr/bin/env bash
# Compile les applis (l'accueil, et la Télécommande si elle est là) sans le SDK Android, puis lance les essais de outils/tests.
# Il faut javac 17 ou plus, python3 et curl. Android 14 (Robolectric, 137 Mo) est gardé dans ~/.cache.
set -euo pipefail
cd "$(dirname "$0")/.."
VERSION=14-robolectric-10818077
JAR="$HOME/.cache/tv-accueil/android-all-$VERSION.jar"
if [ ! -f "$JAR" ]; then
  mkdir -p "$(dirname "$JAR")"
  curl -fsSL --retry 3 -o "$JAR.partiel" \
    "https://repo1.maven.org/maven2/org/robolectric/android-all/$VERSION/android-all-$VERSION.jar"
  mv "$JAR.partiel" "$JAR"
fi
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT

# R.java : les noms des ressources (les numéros ne servent à rien ici).
generer_r() {
  python3 - "$1" "$2" "$3" <<'P'
import os, re, sys
res, paquet, sortie = sys.argv[1:]
noms = {}
for dossier in os.listdir(res):
    genre = dossier.split('-')[0]
    for f in os.listdir(os.path.join(res, dossier)):
        if genre != 'values':
            noms.setdefault(genre, set()).add(f.split('.')[0])
            continue
        for balise, reste in re.findall(r'<(string|color|style|item)\b([^>]*)>', open(os.path.join(res, dossier, f)).read()):
            nom = re.search(r'name="([^"]+)"', reste).group(1).replace('.', '_').replace(':', '_')
            if balise != 'item' or 'type="id"' in reste:
                noms.setdefault('id' if balise == 'item' else balise, set()).add(nom)
n = 1
with open(sortie, 'w') as o:
    o.write(f'package {paquet}; public final class R {{')
    for genre, l in noms.items():
        o.write(f'public static final class {genre} {{')
        for nom in sorted(l):
            o.write(f'public static final int {nom} = {n};')
            n += 1
        o.write('}')
    o.write('}')
P
}

for m in app:tvaccueil telecommande:telecommande; do
  module=${m%%:*}; paquet=io.github.choulio0.${m##*:}
  [ -d "$module" ] || continue
  mkdir -p "$T/$module/r" "$T/$module/classes"
  generer_r "$module/src/main/res" "$paquet" "$T/$module/r/R.java"
  find "$module/src/main/java" outils/tests/android "outils/tests/$module" "$T/$module/r" -name '*.java' > "$T/$module/sources"
  javac -nowarn -Xlint:none -proc:none -encoding UTF-8 -cp "$JAR" -d "$T/$module/classes" "@$T/$module/sources"
  java -Dstdout.encoding=UTF-8 -cp "$T/$module/classes:$JAR" "$paquet.Essais"
done
