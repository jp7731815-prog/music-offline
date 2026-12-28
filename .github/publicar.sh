#!/bin/bash
# Sube un archivo a la descarga de cada app: publicar.sh app archivo
gh release view "$1" >/dev/null 2>&1 || gh release create "$1" --target "$GITHUB_SHA" --latest=false --title "$2" --notes "Descarga el APK e instálalo. La app busca sola las pantallas nuevas."
gh release edit "$1" --title "$2" --latest=false
gh release upload "$1" "$3" --clobber
