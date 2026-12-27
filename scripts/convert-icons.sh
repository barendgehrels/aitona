#!/usr/bin/env bash

# Converts the simple icon as SVG to an .ico file, using magick 

set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"

src="${root}/assets/originals/aitona-icon-two-leaves.svg"
icon_path="webApp/src/webMain/resources/aitona.ico"

magick -density 384 -background none ${src} -define icon:auto-resize=64,48,32,16 ${root}/app/viewer/${icon_path}
magick -density 384 -background none ${src} -define icon:auto-resize=64,48,32,16 ${root}/app/studio/${icon_path}

# Conversion which is uploaded to png2svg and from which the two-leaves version is made (manually)
magick ${root}/assets/originals/aitona_icon.jpg -resize 512x512 -depth 8 ${root}/assets/icon/aitona_icon_depth8.png