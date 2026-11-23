# Wishlist

Ideas we talked about and parked. Not planned yet; pick one up by writing a plan for it.

## Use Lightroom presets (parked 2026-11-23)

Let people reuse Lightroom / Lightroom Mobile presets they already have.

- **XMP import:** read a Lightroom `.xmp` preset (Camera Raw settings in XML) and map what Lumen has: exposure,
  contrast, highlights, shadows, whites, blacks, temperature/tint (relative), vibrance, saturation, clarity, dehaze,
  tone curve, HSL, split toning / colour grading, grain, vignette. Settings with no Lumen match are skipped and listed.
  Lands as a normal photo preset ("Của tôi"), so sharing and deleting already work. Mapping is approximate (different
  processing engines), so each slider's scale needs calibrating against Lightroom output.
- **HALD → LUT:** export a HALD identity image, apply the preset in Lightroom, import the result as a 3D LUT (the app
  already imports `.cube` LUTs as filters). Exact colour, but only global colour (no local or geometry settings).
- Can do both: XMP for editable sliders, HALD for an exact look.
