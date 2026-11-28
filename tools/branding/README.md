# Branding sources

The launcher icon and TV banner are vector drawables in `app/src/main/res/drawable/`:
`ic_launcher_{background,foreground,monochrome}.xml` and `tv_banner.xml`. The motif is an ember sun setting over a Linen wave. The wave is the "underscore", and also water. Colors come from docs/DESIGN.md.

- `motif.py`: the shape helpers (wave, circle, path transform) that generated the drawables.
- `wordmark_path.txt`: "Underscore" in **Source Serif 4 SemiBold**, 64 px, as one SVG path. The banner scales it to 180 units wide (about 0.574) and places it at x=124, centered on y=90, in a 320×180 viewport, beside the motif (x 18–112). It was made by rendering an SVG `<text>` with `rsvg-convert -f svg` (cairo converts text to outlines, with HarfBuzz kerning) and the variable font from google/fonts `ofl/sourceserif4` (SIL Open Font License 1.1). Outlines are fine under the OFL; no font file ships in the app.
- `banner_preview.svg`: the banner as SVG, for previews (`rsvg-convert banner_preview.svg -o banner.png`).
