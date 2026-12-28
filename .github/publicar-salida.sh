#!/bin/bash
# Guarda los resultados en una rama aparte para poder revisarlos.
set -e
T=$(mktemp -d); cp -r salida/. $T/; cd $T
git init -q -b "$1"; git config user.name ci; git config user.email ci@users.noreply.github.com
git add -A; git commit -qm "Resultados de $GITHUB_SHA"
git push -qf "https://x-access-token:$GH_TOKEN@github.com/$GITHUB_REPOSITORY" "$1"
