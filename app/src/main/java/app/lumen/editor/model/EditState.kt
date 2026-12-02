package app.lumen.editor.model

import kotlinx.serialization.Serializable
import app.lumen.editor.R
import androidx.annotation.StringRes
import app.lumen.editor.ui.i18n.Strings

/**
 * The whole, non-destructive description of one edited photo.
 * The source file is never modified; rendering = source + this state.
 */
@Serializable
data class EditState(
    val crop: CropState = CropState(),
    val adjust: Adjustments = Adjustments(),
    val curves: CurvesState = CurvesState(),
    val hsl: HslState = HslState(),
    val filter: FilterState = FilterState(),
    val splitTone: SplitTone = SplitTone(),
    val selective: SelectiveColor = SelectiveColor(),
    val localPoints: List<LocalPoint> = emptyList(),
    val layers: List<Layer> = emptyList(),
    val mosaic: MosaicState = MosaicState(),
    val effect: EffectState = EffectState(),
    val frame: FrameState = FrameState(),
    val warp: WarpState = WarpState(),
    val clone: CloneState = CloneState(),
    val light: LightState = LightState(),
    val regions: List<MaskedRegion> = emptyList(),
    val cutout: CutoutState = CutoutState(),
    val bokeh: BokehState = BokehState(),
    val face: FaceState = FaceState(),
    val makeup: MakeupState = MakeupState(),
    val hair: HairState = HairState(),
    val body: BodyState = BodyState(),
    val removal: RemovalState = RemovalState(),
    val restore: RestoreState = RestoreState(),
    val sky: SkyReplace = SkyReplace(),
    /** AI flash (13 A3); off until the person / depth masks exist. */
    val flash: FlashState = FlashState(),
    /** Colourised black-and-white photo (13 A5); off until DDColor has run. */
    val colorize: ColorizeState = ColorizeState(),
) {
    /** Same geometry, no colour work: used for "hold to compare". */
    fun original(): EditState = EditState(crop = crop)
}

/**
 * Colourise (13 A5): [mapId] = PatchStore id of the 512 × 512 ab map DDColor predicted (R = a + 128, G = b + 128, OpenCV
 * float Lab), recombined with every pixel's own L at preview and export resolution; [strength] 0..1 blends from the
 * photo's own colour to the predicted colour.
 */
@Serializable
data class ColorizeState(val mapId: String? = null, val strength: Float = 1f)

/**
 * Geometry. The crop rectangle is normalised (0..1) in the *rotated canvas*:
 * the source after [quarterTurns] clockwise 90° turns and an optional horizontal flip.
 */
@Serializable
data class CropState(
    val left: Float = 0f,
    val top: Float = 0f,
    val right: Float = 1f,
    val bottom: Float = 1f,
    val quarterTurns: Int = 0,
    val flipH: Boolean = false,
    val flipV: Boolean = false,
    /** Fine rotation in degrees, -45..45. */
    val straighten: Float = 0f,
    /** Locked aspect ratio (width / height in pixels), null = free. */
    val aspect: Float? = null,
    /** Perspective tilt, -1..1 each. */
    val perspectiveH: Float = 0f,
    val perspectiveV: Float = 0f,
    /** Radial lens correction in SOURCE space, -1..1 each (positive k1 removes barrel distortion). */
    val lensK1: Float = 0f,
    val lensK2: Float = 0f,
    /** Lens vignetting compensation, -1..1 (positive brightens the corners). */
    val lensVignette: Float = 0f,
    /** Vertical stretch of a horizontal band of the cropped OUTPUT (0..1, top < bottom); amount 0..1 grows the band by up to 100%. */
    val stretchTop: Float = 0.55f,
    val stretchBottom: Float = 0.95f,
    val stretchAmount: Float = 0f,
) {
    val width get() = right - left
    val height get() = bottom - top

    /** The whole canvas as the Crop tab shows it: no crop and no stretch (the stretch band is defined on the cropped output). */
    fun fullCanvas(): CropState = copy(left = 0f, top = 0f, right = 1f, bottom = 1f, stretchAmount = 0f)
}

@Serializable
data class Adjustments(
    val exposure: Float = 0f,
    val brightness: Float = 0f,
    val light: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val whites: Float = 0f,
    val blacks: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val vibrance: Float = 0f,
    val saturation: Float = 0f,
    val texture: Float = 0f,
    val clarity: Float = 0f,
    val structure: Float = 0f,
    val sharpen: Float = 0f,
    val dehaze: Float = 0f,
    val fade: Float = 0f,
    val grain: Float = 0f,
    val vignette: Float = 0f,
    val vignetteRoundness: Float = 0f,
    val vignetteFeather: Float = 0f,
    /** Local tone mapping 0..1 (13 A2): lifts areas whose edge-aware neighbourhood is dark, keeps bright areas. */
    val localTone: Float = 0f,
    /**
     * Denoise level (13 A1): 0 off, 1 low, 2 medium, 3 high. Not a slider: a CPU pre-filter of the decoded photo at the
     * resolution being rendered (DenoiseMath), so exports are denoised at full resolution.
     */
    val denoise: Int = 0,
) {
    operator fun get(key: AdjustKey): Float = when (key) {
        AdjustKey.Exposure -> exposure
        AdjustKey.Brightness -> brightness
        AdjustKey.Light -> light
        AdjustKey.Contrast -> contrast
        AdjustKey.Highlights -> highlights
        AdjustKey.Shadows -> shadows
        AdjustKey.Whites -> whites
        AdjustKey.Blacks -> blacks
        AdjustKey.Temperature -> temperature
        AdjustKey.Tint -> tint
        AdjustKey.Vibrance -> vibrance
        AdjustKey.Saturation -> saturation
        AdjustKey.Texture -> texture
        AdjustKey.Clarity -> clarity
        AdjustKey.Structure -> structure
        AdjustKey.Sharpen -> sharpen
        AdjustKey.Dehaze -> dehaze
        AdjustKey.Fade -> fade
        AdjustKey.Grain -> grain
        AdjustKey.Vignette -> vignette
        AdjustKey.VignetteRoundness -> vignetteRoundness
        AdjustKey.VignetteFeather -> vignetteFeather
        AdjustKey.LocalTone -> localTone
    }

    fun with(key: AdjustKey, value: Float): Adjustments = when (key) {
        AdjustKey.Exposure -> copy(exposure = value)
        AdjustKey.Brightness -> copy(brightness = value)
        AdjustKey.Light -> copy(light = value)
        AdjustKey.Contrast -> copy(contrast = value)
        AdjustKey.Highlights -> copy(highlights = value)
        AdjustKey.Shadows -> copy(shadows = value)
        AdjustKey.Whites -> copy(whites = value)
        AdjustKey.Blacks -> copy(blacks = value)
        AdjustKey.Temperature -> copy(temperature = value)
        AdjustKey.Tint -> copy(tint = value)
        AdjustKey.Vibrance -> copy(vibrance = value)
        AdjustKey.Saturation -> copy(saturation = value)
        AdjustKey.Texture -> copy(texture = value)
        AdjustKey.Clarity -> copy(clarity = value)
        AdjustKey.Structure -> copy(structure = value)
        AdjustKey.Sharpen -> copy(sharpen = value)
        AdjustKey.Dehaze -> copy(dehaze = value)
        AdjustKey.Fade -> copy(fade = value)
        AdjustKey.Grain -> copy(grain = value)
        AdjustKey.Vignette -> copy(vignette = value)
        AdjustKey.VignetteRoundness -> copy(vignetteRoundness = value)
        AdjustKey.VignetteFeather -> copy(vignetteFeather = value)
        AdjustKey.LocalTone -> copy(localTone = value)
    }
}

enum class AdjustGroup(@StringRes val labelRes: Int) {
    Light(R.string.core_adjgroup_light), Color(R.string.core_adjgroup_color), Detail(R.string.core_adjgroup_detail), Effect(R.string.core_adjgroup_effect);

    val label: String get() = Strings.t(labelRes)
}

enum class AdjustKey(@StringRes val labelRes: Int, val min: Float, val max: Float, val group: AdjustGroup) {
    Exposure(R.string.core_adjust_exposure, -1f, 1f, AdjustGroup.Light),
    Brightness(R.string.core_adjust_brightness, -1f, 1f, AdjustGroup.Light),
    Light(R.string.core_adjust_light, -1f, 1f, AdjustGroup.Light),
    Contrast(R.string.core_adjust_contrast, -1f, 1f, AdjustGroup.Light),
    Highlights(R.string.core_adjust_highlights, -1f, 1f, AdjustGroup.Light),
    Shadows(R.string.core_adjust_shadows, -1f, 1f, AdjustGroup.Light),
    Whites(R.string.core_adjust_whites, -1f, 1f, AdjustGroup.Light),
    Blacks(R.string.core_adjust_blacks, -1f, 1f, AdjustGroup.Light),
    Temperature(R.string.core_adjust_temperature, -1f, 1f, AdjustGroup.Color),
    Tint(R.string.core_adjust_tint, -1f, 1f, AdjustGroup.Color),
    Vibrance(R.string.core_adjust_vibrance, -1f, 1f, AdjustGroup.Color),
    Saturation(R.string.core_adjust_saturation, -1f, 1f, AdjustGroup.Color),
    Texture(R.string.core_adjust_texture, -1f, 1f, AdjustGroup.Detail),
    Clarity(R.string.core_adjust_clarity, -1f, 1f, AdjustGroup.Detail),
    Structure(R.string.core_adjust_structure, -1f, 1f, AdjustGroup.Detail),
    Sharpen(R.string.core_adjust_sharpen, 0f, 1f, AdjustGroup.Detail),
    Dehaze(R.string.core_adjust_dehaze, -1f, 1f, AdjustGroup.Detail),
    Fade(R.string.core_adjust_fade, 0f, 1f, AdjustGroup.Effect),
    Grain(R.string.core_adjust_grain, 0f, 1f, AdjustGroup.Effect),
    Vignette(R.string.core_adjust_vignette, -1f, 1f, AdjustGroup.Effect),
    VignetteRoundness(R.string.core_adjust_vignetteroundness, -1f, 1f, AdjustGroup.Effect),
    VignetteFeather(R.string.core_adjust_vignettefeather, -1f, 1f, AdjustGroup.Effect),
    LocalTone(R.string.core_adjust_localtone, 0f, 1f, AdjustGroup.Light),
    ;

    val label: String get() = Strings.t(labelRes)
}

@Serializable
data class CurvePoint(val x: Float, val y: Float)

@Serializable
data class CurvesState(
    val master: List<CurvePoint> = IDENTITY,
    val red: List<CurvePoint> = IDENTITY,
    val green: List<CurvePoint> = IDENTITY,
    val blue: List<CurvePoint> = IDENTITY,
) {
    val isIdentity get() = master == IDENTITY && red == IDENTITY && green == IDENTITY && blue == IDENTITY

    operator fun get(channel: CurveChannel) = when (channel) {
        CurveChannel.Master -> master
        CurveChannel.Red -> red
        CurveChannel.Green -> green
        CurveChannel.Blue -> blue
    }

    fun with(channel: CurveChannel, points: List<CurvePoint>) = when (channel) {
        CurveChannel.Master -> copy(master = points)
        CurveChannel.Red -> copy(red = points)
        CurveChannel.Green -> copy(green = points)
        CurveChannel.Blue -> copy(blue = points)
    }

    companion object {
        val IDENTITY = listOf(CurvePoint(0f, 0f), CurvePoint(1f, 1f))
    }
}

enum class CurveChannel(val label: String) { Master("RGB"), Red("R"), Green("G"), Blue("B") }

/** Eight hue bands; each value is -1..1. */
@Serializable
data class HslState(
    val hue: List<Float> = ZERO,
    val saturation: List<Float> = ZERO,
    val luminance: List<Float> = ZERO,
) {
    val isIdentity get() = hue.all { it == 0f } && saturation.all { it == 0f } && luminance.all { it == 0f }

    companion object {
        val ZERO = List(HslBand.entries.size) { 0f }
    }
}

enum class HslBand(@StringRes val labelRes: Int, val color: Long) {
    Red(R.string.core_hsl_red, 0xFFE53935),
    Orange(R.string.core_hsl_orange, 0xFFFB8C00),
    Yellow(R.string.core_hsl_yellow, 0xFFFDD835),
    Green(R.string.core_hsl_green, 0xFF43A047),
    Aqua(R.string.core_hsl_aqua, 0xFF00ACC1),
    Blue(R.string.core_hsl_blue, 0xFF1E88E5),
    Purple(R.string.core_hsl_purple, 0xFF8E24AA),
    Magenta(R.string.core_hsl_magenta, 0xFFD81B60),
    ;

    val label: String get() = Strings.t(labelRes)
}

@Serializable
data class FilterState(
    val id: String = "none",
    val intensity: Float = 1f,
    /** Further filters applied in order after [id] (01 §1.8 xếp chồng), at most 4 (5 filters in total). */
    val stack: List<FilterLayer> = emptyList(),
    /** Colour match to a reference photo (13 A4), baked into the filter LUT before the filters; null = none. */
    val match: ColorMatch? = null,
)

/**
 * Lab statistics for colour transfer (13 A4): [src] is the edited photo, [ref] the reference, each
 * (mean L, mean a, mean b, std L, std a, std b). [strength] 0..1 mixes the transfer in.
 */
@Serializable
data class ColorMatch(
    val src: List<Float> = emptyList(),
    val ref: List<Float> = emptyList(),
    val strength: Float = 1f,
)

/**
 * AI flash (13 A3): [personId] / [depthId] are MaskStore ids of the person mask and the depth map. [flash] 0..1 lights
 * the person as if from the camera; [ambient] -1..1 darkens (-) or lifts (+) the background, more the farther it is.
 */
@Serializable
data class FlashState(
    val personId: String? = null,
    val depthId: String? = null,
    val flash: Float = 0.6f,
    val ambient: Float = -0.2f,
)

/** One stacked filter: a look id and its own strength 0..1. */
@Serializable
data class FilterLayer(val id: String, val intensity: Float = 1f)

/**
 * Split toning: tint shadows and highlights separately. Hues are 0..1 around the colour
 * wheel, amounts 0..1, balance -1..1 moves the shadow/highlight boundary.
 */
@Serializable
data class SplitTone(
    val shadowHue: Float = 0.6f,
    val shadowAmount: Float = 0f,
    val highlightHue: Float = 0.1f,
    val highlightAmount: Float = 0f,
    val balance: Float = 0f,
    /** Third wheel (01 §1.5): tint for the midtones; handled by the shader's wheel block, not by isIdentity. */
    val midHue: Float = 0.08f,
    val midAmount: Float = 0f,
) {
    val isIdentity get() = shadowAmount == 0f && highlightAmount == 0f
}

/** Picks one colour on the photo and shifts hue, saturation and brightness of similar colours. */
@Serializable
data class SelectiveColor(
    val active: Boolean = false,
    /** Picked hue, 0..1. */
    val hue: Float = 0f,
    /** Half-width of the affected hue band, 0.05..0.5. */
    val range: Float = 0.15f,
    /** -1..1 maps to -60..+60 degrees. */
    val hueShift: Float = 0f,
    val saturation: Float = 0f,
    val luminance: Float = 0f,
)

/** One local adjustment spot. Position is normalised in the SOURCE image so it survives crop changes. */
@Serializable
data class LocalPoint(
    val x: Float,
    val y: Float,
    /** Fraction of the source short side, 0.05..1. */
    val radius: Float = 0.25f,
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val saturation: Float = 0f,
    val temperature: Float = 0f,
) {
    companion object {
        const val MAX = 8
    }
}

/** Brush-painted cover-up. Strokes live in SOURCE uv so they follow the photo through crop and rotation. */
@Serializable
data class MosaicState(
    /** pixel | blur */
    val style: String = "pixel",
    /** Cell size or blur radius, fraction of the source short side, 0.005..0.1. */
    val size: Float = 0.03f,
    val strokes: List<Stroke> = emptyList(),
)

/** One art effect applied after the look. [amount] is the effect's own parameter, 0..1. */
@Serializable
data class EffectState(val id: String = "none", val intensity: Float = 1f, val amount: Float = 0.5f)

/** Canvas around the finished photo: padding, background and rounded corners. Applied last, at export. */
@Serializable
data class FrameState(
    val active: Boolean = false,
    /** 0:0 keeps the image's own aspect. */
    val aspectW: Int = 0,
    val aspectH: Int = 0,
    /** Fraction of the canvas short side, 0..0.3. */
    val padding: Float = 0.05f,
    /** color | gradient | blur */
    val background: String = "color",
    val color: Long = 0xFFFFFFFF,
    val color2: Long = 0xFFE8D5C4,
    /** Fraction of the image short side, 0..0.2. */
    val cornerRadius: Float = 0f,
    val shadow: Boolean = false,
    /** Decorative frame (13 D7): none or one of FrameDecor.STYLES. */
    val style: String = "none",
)

/** One liquify stroke. Points are in SOURCE uv so the warp follows the photo through crop and rotation. */
@Serializable
data class WarpStroke(
    /** push | bloat | pinch | restore */
    val mode: String = "push",
    /** Fraction of the source short side, 0.01..0.4. */
    val radius: Float = 0.08f,
    val strength: Float = 0.5f,
    val points: List<Float> = emptyList(),
)

/** Manual reshape: scales the inside of an ellipse. Centre in SOURCE uv, radii as fractions of the source short side. */
@Serializable
data class Reshape(
    val cx: Float,
    val cy: Float,
    val rx: Float = 0.15f,
    val ry: Float = 0.25f,
    val rotation: Float = 0f,
    /** -1 shrinks, 1 enlarges. */
    val amount: Float = 0f,
)

@Serializable
data class WarpState(val strokes: List<WarpStroke> = emptyList(), val reshapes: List<Reshape> = emptyList())

/** Clone-stamp or healing stroke. Pixels under the stroke come from (p + d), all in SOURCE uv. */
@Serializable
data class CloneStroke(
    /**
     * clone | heal | conceal (03 §3.2 遮瑕笔: fill with the surrounding skin tone, keep fine texture; ignores dx/dy)
     * | hair (13 B12 grow hair: procedural strands of [color] along [angle], laid out by [seed]; ignores dx/dy)
     */
    val mode: String = "clone",
    /** Fraction of the source short side. */
    val width: Float = 0.05f,
    val hardness: Float = 0.5f,
    val dx: Float = 0f,
    val dy: Float = 0f,
    val points: List<Float> = emptyList(),
    /** Grow hair: kept in the stroke so the strands redraw identically at any resolution. */
    val seed: Int = 0,
    /** Grow hair: strand colour (ARGB), measured from the nearest hair when the stroke was painted. */
    val color: Long = 0L,
    /** Grow hair: strand direction in radians (image space, y down), from the nearby hair. */
    val angle: Float = 0f,
)

@Serializable
data class CloneState(val strokes: List<CloneStroke> = emptyList())

/** Light effects (01 §1.12). Positions are in SOURCE uv, like local points, so they follow crop and rotation. */
@Serializable
data class LightState(
    val rays: RayLight = RayLight(),
    val ambient: AmbientLight = AmbientLight(),
    val spots: List<SpotLight> = emptyList(),
    val leak: LeakLight = LeakLight(),
)

/** Tyndall rays streaming from (x, y) toward [angle] degrees (0 = right, 90 = down). Off while intensity is 0. */
@Serializable
data class RayLight(
    val x: Float = 0.2f,
    val y: Float = 0.1f,
    val angle: Float = 60f,
    /** Cone width, 0..1 (1 = 180 degrees). */
    val spread: Float = 0.4f,
    /** Fraction of the source diagonal, 0.1..1.5. */
    val length: Float = 0.9f,
    val intensity: Float = 0f,
    val color: Long = 0xFFFFF1D6,
)

/** Coloured wash from one side of the photo; [id] picks a preset pair of colours ("none" = off). */
@Serializable
data class AmbientLight(val id: String = "none", val intensity: Float = 0.5f, val angle: Float = 45f)

/** A soft circle of light: exposure and warmth inside [radius] (fraction of the source short side). At most 4. */
@Serializable
data class SpotLight(val x: Float, val y: Float, val radius: Float = 0.2f, val exposure: Float = 0.5f, val warmth: Float = 0f) {
    companion object { const val MAX = 4 }
}

/** Procedural light leak or lens flare ("none" = off) anchored at (x, y). */
@Serializable
data class LeakLight(val id: String = "none", val intensity: Float = 0.6f, val x: Float = 0.85f, val y: Float = 0.15f)

/**
 * Local mask (01 §1.7): colour adjustments limited to a radial, linear or brushed area. Positions in SOURCE uv.
 * radial: ellipse at (x, y) with radii rx, ry (fractions of the source short side) and [rotation] degrees; full inside, fading over [feather].
 * linear: full effect at (x, y), fading to none at (x2, y2).
 * brush: painted [strokes] (Stroke.points in SOURCE uv, width a fraction of the source short side).
 */
@Serializable
data class MaskedRegion(
    /** radial | linear | brush | subject (the cutout tool's mask; invert = the background) | sky (the mask [maskId]) */
    val kind: String = "radial",
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val x2: Float = 0.5f,
    val y2: Float = 0.8f,
    val rx: Float = 0.25f,
    val ry: Float = 0.25f,
    val rotation: Float = 0f,
    val feather: Float = 0.5f,
    val invert: Boolean = false,
    val strokes: List<Stroke> = emptyList(),
    val exposure: Float = 0f,
    val contrast: Float = 0f,
    val highlights: Float = 0f,
    val shadows: Float = 0f,
    val saturation: Float = 0f,
    val temperature: Float = 0f,
    val tint: Float = 0f,
    val clarity: Float = 0f,
    /** Filter strength inside the region, −1..1: −1 removes the filter (01 §1.8 filtermask), +1 doubles it. */
    val filter: Float = 0f,
    /** Sky regions: MaskStore id of the sky mask (SkyMask, from the depth map). */
    val maskId: String? = null,
) {
    companion object { const val MAX = 4 }
}

/**
 * Background removal (06 §6.2–6.4). The AI mask is a file (see MaskStore) sampled in SOURCE uv, so it follows crop,
 * rotation and warp. [strokes] refine it: brush "solid" adds, "eraser" removes (Stroke.points in SOURCE uv, width a
 * fraction of the source short side). Nothing changes the image while [background] is "keep" and the outline/shadow are 0.
 */
@Serializable
data class CutoutState(
    /** subject (U²-Netp) | portrait (MODNet) | tap (MobileSAM from [tapPoints]); which model produced [maskId]. Strokes may also use brush "quick" (06 §6.2 cọ nhanh:
     *  grows the mask over similar colour under the stroke, stopping at edges). */
    val mode: String = "subject",
    /** MaskStore id of the AI mask, null until the model has run. */
    val maskId: String? = null,
    val strokes: List<Stroke> = emptyList(),
    /** Edge softness 0..1 and grow (+) / shrink (−) −1..1, both as fractions of a small radius. */
    val feather: Float = 0.2f,
    val shift: Float = 0f,
    val invert: Boolean = false,
    /** keep | transparent | color | gradient | blur | image */
    val background: String = "keep",
    val color: Long = 0xFFFFFFFF,
    val color2: Long = 0xFF8EC5FC,
    /** Gradient direction in degrees, 0 = left to right. */
    val angle: Float = 90f,
    /** Background blur strength 0..1 for "blur". */
    val blur: Float = 0.6f,
    /** Outline around the subject (06 §6.3): width 0..1 (0 = off) and colour. */
    val outlineWidth: Float = 0f,
    val outlineColor: Long = 0xFFFFFFFF,
    /** Soft drop shadow under the subject, 0..1 (0 = off). */
    val shadow: Float = 0f,
    /** solid | dashed | glow | double | pencil | dots */
    val outlineStyle: String = "solid",
    /** Second outline, outside the first: width 0..1 (0 = off) and colour. */
    val outline2Width: Float = 0f,
    val outline2Color: Long = 0xFF222222,
    /** Shadow offset (fractions of the output short side, + = right / down), softness 0..1 and colour. */
    val shadowX: Float = 0.01f,
    val shadowY: Float = 0.015f,
    val shadowBlur: Float = 0.5f,
    val shadowColor: Long = 0xFF000000,
    /** Edge smoothing 0..1 (rounds jagged mask edges) and hair refine 0..1 (edges follow the photo, guided filter). */
    val edgeSmooth: Float = 0f,
    val hairRefine: Float = 0f,
    /** Tap-to-select prompts (06 §6.1 point mask, MobileSAM): (u, v, label) triples in SOURCE uv, label 1 = keep, 0 = remove. */
    val tapPoints: List<Float> = emptyList(),
    /** Photo for the "image" background (a draft source path), its zoom 1..4 and position −1..1 (engine/BackgroundPlate). */
    val bgImage: String? = null,
    val bgScale: Float = 1f,
    val bgX: Float = 0f,
    val bgY: Float = 0f,
)

/** Background blur (06 §6.5). [amount] 0 = off: the image is identical to having no bokeh at all. */
@Serializable
data class BokehState(
    /** dslr (depth map + subject mask) | classic (subject mask only, even blur behind it). */
    val mode: String = "dslr",
    /** MaskStore id of the normalised depth map (255 = nearest), null until the model has run; always null in classic mode. */
    val depthId: String? = null,
    /** MaskStore id of the subject mask (U²-Netp), null if none was found. */
    val maskId: String? = null,
    /** Focus point in SOURCE uv; null = focus on the subject (or the nearest depth when there is no subject). */
    val focusX: Float? = null,
    val focusY: Float? = null,
    /** Aperture 0..1: the largest blur radius. */
    val amount: Float = 0f,
    /** Depth-of-field band 0..1 around the focus depth that stays sharp (虚化远近). */
    val range: Float = 0.15f,
    /** Subject edge softness 0..1 (轮廓柔化). */
    val feather: Float = 0.3f,
    /** disc | hexagon | heart | star | cateye | swirl | bubble */
    val shape: String = "disc",
    /** Highlight (bokeh ball) boost 0..1. */
    val highlight: Float = 0.4f,
    /** Brush: "solid" keeps an area sharp, "eraser" forces blur; points SOURCE uv, width = fraction of the source short side. */
    val strokes: List<Stroke> = emptyList(),
)

/** Face pipeline edits (03): detected faces live in FaceStore under [dataId]; [edits] holds one entry per face index. */
@Serializable
data class FaceState(
    /** FaceStore id of the detected faces (landmarks), null until detection has run. */
    val dataId: String? = null,
    val edits: List<FaceEdit> = emptyList(),
)

/** Per-face beauty and reshape values. All 0 = no change. */
@Serializable
data class FaceEdit(
    /** Index into the detected faces (sorted left to right). */
    val index: Int = 0,
    /** Auto-beauty slider position 0..1 (03 §3.1); the values below hold what it set. */
    val auto: Float = 0f,
    // Skin and features, 0..1 (tone −1 darker/warmer .. 1 fairer).
    val smooth: Float = 0f,
    val even: Float = 0f,
    val tone: Float = 0f,
    val eyeBright: Float = 0f,
    val darkCircles: Float = 0f,
    val teeth: Float = 0f,
    // Reshape, −1..1 (03 §3.4).
    val slim: Float = 0f,
    val jaw: Float = 0f,
    val chin: Float = 0f,
    val forehead: Float = 0f,
    val eyeSize: Float = 0f,
    val eyeDistance: Float = 0f,
    val nose: Float = 0f,
    val mouth: Float = 0f,
    // Lines and texture, 0..1 (03 §3.2, 3.3): forehead / crow's-feet / under-eye wrinkles, nasolabial folds, lines around
    // the mouth, and skin texture given back after smoothing.
    val wrinkles: Float = 0f,
    val smileLines: Float = 0f,
    val mouthLines: Float = 0f,
    val texture: Float = 0f,
    /** Hairline (04 §4.2 发际线), −1..1: positive lowers the hairline (smaller forehead). */
    val hairline: Float = 0f,
    /** Makeup of this face (04 §4.1); baked separately from the beauty masks. */
    val makeup: Makeup = Makeup(),
    // Batch 24 (13 B3): under-eye bags, tear troughs and neck lines, 0..1, lifted like the other lines (maskC).
    val eyeBags: Float = 0f,
    val tearTrough: Float = 0f,
    val neckLines: Float = 0f,
    // 13 B4: plump (temples, cheek hollows), lift, apple cheeks, forehead fill, 0..1: a small bulge / lift warp plus soft light.
    val plump: Float = 0f,
    val lift: Float = 0f,
    val cheeks: Float = 0f,
    val foreheadFill: Float = 0f,
    /** 13 B5: double chin, 0..1: the area under the jaw is pulled up toward the jawline. */
    val doubleChin: Float = 0f,
    /** 13 B7: symmetry, 0..1: landmarks move toward the mean of themselves and their mirror across the face axis. */
    val symmetry: Float = 0f,
    /** 13 B8: male mode: auto beauty uses the male set, the beard area is smoothed less, makeup keeps foundation, contour, brows. */
    val male: Boolean = false,
)
