package dev.triplea.addons.feature

import java.util.Random
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A procedural "astral" night sky: a dark gradient, warped-noise nebula clouds with darker storm patches, a faint
 * Milky Way band and a star field. It has no Minecraft dependency at all: it only turns a direction into a color and
 * writes quads (as position + ARGB) to a [Sink]. [dev.triplea.addons.feature.AstralSky] feeds that to the game.
 *
 * Everything that does not change while you look around (nebula colors, star positions) is computed once in the
 * constructor; [emit] then only rotates the visible part of it and sets the twinkle.
 */
class AstralSkyModel(val palette: Int, val nebulaPercent: Int, val starPercent: Int, val planet: Boolean = true) {

    fun interface Sink {
        fun vertex(x: Float, y: Float, z: Float, argb: Int)
    }

    /** Vertex with texture coordinates (for the baked sky picture). */
    fun interface UvSink {
        fun vertex(x: Float, y: Float, z: Float, u: Float, v: Float)
    }

    class Palette(
        val zenith: FloatArray,
        val horizon: FloatArray,
        /** Four nebula colors from the dark body of a cloud to its bright edge. */
        val ramp: Array<FloatArray>,
        /** Secondary hue that appears in patches. */
        val tint: FloatArray,
        /**
         * Cloudy night style (see [shadeStorm]): ramp is then dark storm cloud, light cloud, wisp highlight and
         * horizon haze, and tint is the lavender of some clouds.
         */
        val storm: Boolean = false,
        /** How bright the Milky Way band (with its dust lanes and warm core) is. */
        val milkyWay: Float = 0.35f,
        /** Color of the small emission nebulae (pink/red knots) along the band. */
        val knot: FloatArray = floatArrayOf(1.00f, 0.32f, 0.50f),
        /** Planet surface: two band colors and the atmosphere rim. */
        val planetA: FloatArray? = null,
        val planetB: FloatArray? = null,
        val atmosphere: FloatArray? = null,
        /** Scales the nebula slider for this palette (deep-space palettes have little nebula). */
        val nebulaScale: Float = 1f,
    )

    companion object {
        const val YAW = 128
        const val PITCH = 64
        const val MAX_STARS = 2400
        private const val GLOW_MIN_BRIGHTNESS = 0.8f
        private const val GLOW_RIM = 8

        val PALETTES: List<Palette> = listOf(
            // 0 teal: the dark teal nebula of the reference picture
            Palette(
                zenith = floatArrayOf(0.010f, 0.016f, 0.040f),
                horizon = floatArrayOf(0.020f, 0.058f, 0.082f),
                ramp = arrayOf(
                    floatArrayOf(0.015f, 0.070f, 0.120f),
                    floatArrayOf(0.050f, 0.240f, 0.320f),
                    floatArrayOf(0.200f, 0.550f, 0.660f),
                    floatArrayOf(0.620f, 0.880f, 0.920f),
                ),
                tint = floatArrayOf(0.20f, 0.10f, 0.38f),
            ),
            // 1 blue
            Palette(
                zenith = floatArrayOf(0.008f, 0.012f, 0.050f),
                horizon = floatArrayOf(0.020f, 0.040f, 0.110f),
                ramp = arrayOf(
                    floatArrayOf(0.020f, 0.050f, 0.160f),
                    floatArrayOf(0.070f, 0.150f, 0.400f),
                    floatArrayOf(0.220f, 0.380f, 0.780f),
                    floatArrayOf(0.620f, 0.740f, 1.000f),
                ),
                tint = floatArrayOf(0.30f, 0.12f, 0.45f),
            ),
            // 2 purple
            Palette(
                zenith = floatArrayOf(0.020f, 0.008f, 0.045f),
                horizon = floatArrayOf(0.050f, 0.020f, 0.090f),
                ramp = arrayOf(
                    floatArrayOf(0.060f, 0.020f, 0.140f),
                    floatArrayOf(0.220f, 0.070f, 0.380f),
                    floatArrayOf(0.500f, 0.200f, 0.620f),
                    floatArrayOf(0.900f, 0.620f, 0.950f),
                ),
                tint = floatArrayOf(0.10f, 0.18f, 0.45f),
            ),
            // 3 aurora green
            Palette(
                zenith = floatArrayOf(0.006f, 0.014f, 0.030f),
                horizon = floatArrayOf(0.010f, 0.055f, 0.060f),
                ramp = arrayOf(
                    floatArrayOf(0.010f, 0.090f, 0.090f),
                    floatArrayOf(0.050f, 0.320f, 0.250f),
                    floatArrayOf(0.180f, 0.680f, 0.420f),
                    floatArrayOf(0.620f, 0.980f, 0.720f),
                ),
                tint = floatArrayOf(0.12f, 0.20f, 0.50f),
            ),
            // 4 storm: a cloudy night like the SunR AstralSky look: blue-grey sky, soft grey-lavender clouds, dark storm
            // clouds, a misty glow on the horizon and stars showing between the clouds
            Palette(
                zenith = floatArrayOf(0.100f, 0.125f, 0.170f),
                horizon = floatArrayOf(0.220f, 0.290f, 0.340f),
                ramp = arrayOf(
                    floatArrayOf(0.035f, 0.042f, 0.058f), // storm cloud
                    floatArrayOf(0.400f, 0.440f, 0.520f), // light cloud
                    floatArrayOf(0.550f, 0.580f, 0.650f), // wisp highlight
                    floatArrayOf(0.280f, 0.370f, 0.410f), // horizon haze
                ),
                tint = floatArrayOf(0.460f, 0.400f, 0.520f),
                storm = true,
                milkyWay = 0.22f,
            ),
            // 5 galaxy: deep space, a bright Milky Way with dark dust lanes and a warm core, little nebula
            Palette(
                zenith = floatArrayOf(0.004f, 0.006f, 0.016f),
                horizon = floatArrayOf(0.012f, 0.018f, 0.040f),
                ramp = arrayOf(
                    floatArrayOf(0.010f, 0.020f, 0.060f),
                    floatArrayOf(0.050f, 0.090f, 0.220f),
                    floatArrayOf(0.180f, 0.260f, 0.520f),
                    floatArrayOf(0.550f, 0.650f, 0.950f),
                ),
                tint = floatArrayOf(0.40f, 0.14f, 0.30f),
                milkyWay = 1.0f,
                nebulaScale = 0.30f,
                planetA = floatArrayOf(0.80f, 0.56f, 0.34f),
                planetB = floatArrayOf(0.48f, 0.30f, 0.20f),
                atmosphere = floatArrayOf(1.00f, 0.75f, 0.50f),
            ),
            // 6 nebula: a colorful emission nebula (magenta, orange and blue), like the classic space photos
            Palette(
                zenith = floatArrayOf(0.012f, 0.006f, 0.028f),
                horizon = floatArrayOf(0.040f, 0.016f, 0.050f),
                ramp = arrayOf(
                    floatArrayOf(0.080f, 0.015f, 0.090f),
                    floatArrayOf(0.300f, 0.040f, 0.240f),
                    floatArrayOf(0.700f, 0.200f, 0.400f),
                    floatArrayOf(1.000f, 0.700f, 0.550f),
                ),
                tint = floatArrayOf(0.10f, 0.30f, 0.60f),
                milkyWay = 0.55f,
                nebulaScale = 0.70f,
                knot = floatArrayOf(1.00f, 0.55f, 0.25f),
                planetA = floatArrayOf(0.35f, 0.55f, 0.85f),
                planetB = floatArrayOf(0.16f, 0.26f, 0.55f),
                atmosphere = floatArrayOf(0.55f, 0.80f, 1.00f),
            ),
        )

        /** Angular radius of the planet, radians. */
        private const val PLANET_R = 0.21f

        // ───────── noise ─────────
        private fun hash3(x: Int, y: Int, z: Int, seed: Int): Float {
            var h = (seed * 668265263) xor (x * 374761393) xor (y * 1274126177) xor (z * 1103515245)
            h = (h xor (h ushr 13)) * 1274126177
            h = h xor (h ushr 16)
            return (h and 0xFFFF) / 65535f
        }

        private fun fade(t: Float) = t * t * t * (t * (t * 6f - 15f) + 10f)

        private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

        private fun valueNoise(x: Float, y: Float, z: Float, seed: Int): Float {
            val xf = floor(x)
            val yf = floor(y)
            val zf = floor(z)
            val xi = xf.toInt()
            val yi = yf.toInt()
            val zi = zf.toInt()
            val u = fade(x - xf)
            val v = fade(y - yf)
            val w = fade(z - zf)
            val x00 = lerp(hash3(xi, yi, zi, seed), hash3(xi + 1, yi, zi, seed), u)
            val x10 = lerp(hash3(xi, yi + 1, zi, seed), hash3(xi + 1, yi + 1, zi, seed), u)
            val x01 = lerp(hash3(xi, yi, zi + 1, seed), hash3(xi + 1, yi, zi + 1, seed), u)
            val x11 = lerp(hash3(xi, yi + 1, zi + 1, seed), hash3(xi + 1, yi + 1, zi + 1, seed), u)
            return lerp(lerp(x00, x10, v), lerp(x01, x11, v), w)
        }

        private fun fbm(x: Float, y: Float, z: Float, octaves: Int, seed: Int): Float {
            var amp = 0.5f
            var freq = 1f
            var sum = 0f
            var norm = 0f
            for (o in 0 until octaves) {
                sum += amp * valueNoise(x * freq, y * freq, z * freq, seed + o * 131)
                norm += amp
                freq *= 2.03f
                amp *= 0.5f
            }
            return sum / norm
        }

        private fun smoothstep(e0: Float, e1: Float, x: Float): Float {
            val t = ((x - e0) / (e1 - e0)).coerceIn(0f, 1f)
            return t * t * (3f - 2f * t)
        }

        fun packColor(r: Float, g: Float, b: Float): Int {
            val ri = (r.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            val gi = (g.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            val bi = (b.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            return (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
        }

        fun packColorA(r: Float, g: Float, b: Float, a: Float): Int {
            val ai = (a.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            return (packColor(r, g, b) and 0x00FFFFFF) or (ai shl 24)
        }
    }

    private val pal: Palette = PALETTES[palette.coerceIn(0, PALETTES.size - 1)]
    private val strength = nebulaPercent.coerceIn(0, 100) / 100f * 1.3f * pal.nebulaScale

    // ───────────────────────── Sky color ─────────────────────────
    /**
     * Color of the sky in direction (dx, dy, dz) (unit vector, y up) written to [out] as r, g, b in 0..1.
     * Returns how much nebula covers that direction (0..1), used to dim the stars behind it.
     */
    fun shade(dx: Float, dy: Float, dz: Float, out: FloatArray): Float {
        if (pal.storm) return shadeStorm(dx, dy, dz, out)
        // Base gradient: dark zenith, slightly lighter horizon, darker again below it
        val up = smoothstep(-0.05f, 0.75f, dy)
        var r = lerp(pal.horizon[0], pal.zenith[0], up)
        var g = lerp(pal.horizon[1], pal.zenith[1], up)
        var b = lerp(pal.horizon[2], pal.zenith[2], up)
        if (dy < 0f) {
            val d = 1f - 0.6f * smoothstep(0f, 0.5f, -dy)
            r *= d; g *= d; b *= d
        }

        // Domain-warped noise gives the swirling, cloud-like shapes
        val px = dx * 1.35f + 11.3f
        val py = dy * 1.6f + 4.1f
        val pz = dz * 1.35f - 7.7f
        val qx = fbm(px + 1.7f, py + 9.2f, pz + 3.1f, 3, 11) - 0.5f
        val qy = fbm(px + 8.3f, py + 2.8f, pz + 5.5f, 3, 23) - 0.5f
        val qz = fbm(px + 4.2f, py + 6.6f, pz + 1.9f, 3, 37) - 0.5f
        val n = fbm(px + 2.4f * qx, py + 2.4f * qy, pz + 2.4f * qz, 6, 5)

        val cloud = smoothstep(0.31f, 0.63f, n)
        val bandPos = (dy - 0.12f) / 0.6f
        val band = 0.30f + 0.70f * exp(-bandPos * bandPos)
        val a = (cloud * band * strength).coerceIn(0f, 1f)

        // Nebula color ramp
        val t = cloud * 2.35f
        val seg = t.toInt().coerceIn(0, 2)
        val f = t - seg
        val c0 = pal.ramp[seg]
        val c1 = pal.ramp[seg + 1]
        val nr = lerp(c0[0], c1[0], f)
        val ng = lerp(c0[1], c1[1], f)
        val nb = lerp(c0[2], c1[2], f)
        val mix = (a * 1.15f).coerceIn(0f, 1f)
        r = lerp(r, nr, mix)
        g = lerp(g, ng, mix)
        b = lerp(b, nb, mix)

        // Wispy fine detail on the bright parts
        val detail = (fbm(px * 2.0f, py * 2.0f, pz * 2.0f, 4, 41) - 0.5f) * 0.42f * cloud * cloud * strength
        r += pal.ramp[3][0] * detail
        g += pal.ramp[3][1] * detail
        b += pal.ramp[3][2] * detail

        // Patches of a second hue
        val tintAmount = smoothstep(0.55f, 0.80f, fbm(px * 0.6f + 20f, py * 0.6f, pz * 0.6f - 10f, 3, 61)) * a * 0.55f
        r += pal.tint[0] * tintAmount
        g += pal.tint[1] * tintAmount
        b += pal.tint[2] * tintAmount

        // Darker storm patches, like the overcast areas of the reference picture
        val dark = smoothstep(0.50f, 0.76f, fbm(px * 0.8f - 5f, py * 0.9f + 3f, pz * 0.8f + 12f, 3, 77)) * band
        val dim = 1f - 0.65f * dark * (0.4f + 0.6f * strength.coerceAtMost(1f))
        r *= dim; g *= dim; b *= dim

        out[0] = r; out[1] = g; out[2] = b
        var cover = (a * 0.8f + dark * 0.5f).coerceIn(0f, 1f)
        // Milky Way, behind the darker patches
        addMilkyWay(dx, dy, dz, out, dim * (1f - 0.4f * a))
        cover = applyPlanet(dx, dy, dz, out, cover)
        out[0] = out[0].coerceIn(0f, 1f)
        out[1] = out[1].coerceIn(0f, 1f)
        out[2] = out[2].coerceIn(0f, 1f)
        return cover
    }

    // ───────────────────────── Milky Way ─────────────────────────
    // Galactic plane normal and the direction of the galactic core (on the band, about 35° above the horizon)
    private val gnx: Float
    private val gny: Float
    private val gnz: Float
    private val gcx: Float
    private val gcy: Float
    private val gcz: Float
    private val mwAmount = pal.milkyWay * (0.45f + 0.55f * nebulaPercent.coerceIn(0, 100) / 100f)

    init {
        var nx = 0.78f; var ny = 0.30f; var nz = 0.55f
        val nl = sqrt(nx * nx + ny * ny + nz * nz)
        nx /= nl; ny /= nl; nz /= nl
        gnx = nx; gny = ny; gnz = nz
        // Highest point of the band: up minus its normal part
        var e1x = -nx * ny; var e1y = 1f - ny * ny; var e1z = -nz * ny
        val el = sqrt(e1x * e1x + e1y * e1y + e1z * e1z)
        e1x /= el; e1y /= el; e1z /= el
        val e2x = ny * e1z - nz * e1y
        val e2y = nz * e1x - nx * e1z
        val e2z = nx * e1y - ny * e1x
        val ct = (sin(Math.toRadians(35.0)).toFloat() / e1y).coerceIn(-1f, 1f)
        val st = sqrt(1f - ct * ct)
        gcx = ct * e1x + st * e2x
        gcy = ct * e1y + st * e2y
        gcz = ct * e1z + st * e2z
    }

    /** How close a direction is to the middle of the Milky Way band (0..1), for the density of the baked stars. */
    private fun mwBand(dx: Float, dy: Float, dz: Float): Float {
        val lat = dx * gnx + dy * gny + dz * gnz
        return exp(-(lat / 0.16f) * (lat / 0.16f))
    }

    /**
     * The Milky Way: a band of star clouds along a tilted great circle, wider and warmer towards the galactic core,
     * cut by dark dust lanes, with small pink emission nebulae along it. Added to [out]; [vis] dims it (clouds).
     */
    private fun addMilkyWay(dx: Float, dy: Float, dz: Float, out: FloatArray, vis: Float) {
        if (mwAmount <= 0.001f || vis <= 0.001f) return
        val lat = dx * gnx + dy * gny + dz * gnz
        if (lat * lat > 0.30f) return // far from the band
        val toCore = dx * gcx + dy * gcy + dz * gcz
        val coreProx = smoothstep(0.2f, 1f, toCore)
        val width = 0.11f + 0.11f * coreProx
        val band = exp(-(lat / width) * (lat / width))
        if (band < 0.01f) return

        val qx = dx * 4.0f + 3.3f
        val qy = dy * 4.0f - 1.7f
        val qz = dz * 4.0f + 8.1f
        val clouds = fbm(qx, qy, qz, 5, 101)
        val warp = fbm(qx * 0.5f + 7f, qy * 0.5f, qz * 0.5f, 3, 103) - 0.5f
        val dust = smoothstep(0.47f, 0.68f, fbm(qx * 1.5f + warp * 2f, qy * 1.5f + warp * 2f, qz * 1.5f, 5, 107)) *
            exp(-(lat / (width * 0.6f)) * (lat / (width * 0.6f)))
        val glow = band * (0.25f + 0.75f * smoothstep(0.30f, 0.75f, clouds)) * (1f - 0.88f * dust)

        // Warm bulge around the core
        val coreDist = (1f - toCore).coerceAtLeast(0f)
        val bulge = exp(-coreDist / 0.035f) * exp(-(lat / 0.12f) * (lat / 0.12f)) * (1f - 0.6f * dust)

        // Emission knots
        val knots = smoothstep(0.66f, 0.82f, fbm(qx * 2.3f + 11f, qy * 2.3f, qz * 2.3f - 4f, 3, 109)) * band * (1f - dust)

        val k = mwAmount * vis
        out[0] += (0.62f * glow * 0.60f + 1.00f * bulge * 0.55f + pal.knot[0] * knots * 0.30f) * k
        out[1] += (0.70f * glow * 0.60f + 0.80f * bulge * 0.55f + pal.knot[1] * knots * 0.30f) * k
        out[2] += (0.90f * glow * 0.60f + 0.58f * bulge * 0.55f + pal.knot[2] * knots * 0.30f) * k
    }

    // ───────────────────────── Planet ─────────────────────────
    // Direction of the planet (yaw 40°, 24° above the horizon) and a tangent basis around it
    private val pcx: Float
    private val pcy: Float
    private val pcz: Float
    private val p1x: Float
    private val p1y: Float
    private val p1z: Float
    private val p2x: Float
    private val p2y: Float
    private val p2z: Float
    private val planetCosOuter = cos(PLANET_R * 2.3f)
    private val planetSin = sin(PLANET_R)
    private val planetA = pal.planetA ?: floatArrayOf(pal.ramp[2][0] * 0.9f + 0.10f, pal.ramp[2][1] * 0.9f + 0.08f, pal.ramp[2][2] * 0.9f + 0.05f)
    private val planetB = pal.planetB ?: floatArrayOf(pal.tint[0] * 0.8f + 0.06f, pal.tint[1] * 0.8f + 0.05f, pal.tint[2] * 0.8f + 0.08f)
    private val atmo = pal.atmosphere ?: pal.ramp[3]

    init {
        val yaw = Math.toRadians(40.0)
        val el = Math.toRadians(24.0)
        pcx = (cos(el) * sin(yaw)).toFloat()
        pcy = sin(el).toFloat()
        pcz = (cos(el) * cos(yaw)).toFloat()
        // right = up x c (horizontal), up' = c x right
        var rx = 1f * pcz - 0f
        var ry = 0f
        var rz = -pcx
        val rl = sqrt(rx * rx + ry * ry + rz * rz)
        rx /= rl; ry /= rl; rz /= rl
        p1x = rx; p1y = ry; p1z = rz
        p2x = pcy * rz - pcz * ry
        p2y = pcz * rx - pcx * rz
        p2z = pcx * ry - pcy * rx
    }

    /** The direction is on the planet disk (with a small margin): no stars there. */
    private fun onPlanet(dx: Float, dy: Float, dz: Float): Boolean =
        planet && dx * pcx + dy * pcy + dz * pcz > cos(PLANET_R * 1.06f)

    /**
     * A ringed planet: lit from one side with a soft terminator, cloud bands, an atmosphere rim and glow, and a tilted
     * ring that passes behind the planet at the top and in front of it at the bottom. Drawn over [out]. Returns the new
     * coverage (how much it hides the stars behind it).
     */
    private fun applyPlanet(dx: Float, dy: Float, dz: Float, out: FloatArray, cover: Float): Float {
        if (!planet) return cover
        val c = dx * pcx + dy * pcy + dz * pcz
        if (c < planetCosOuter) return cover
        val sx = (dx * p1x + dy * p1y + dz * p1z) / planetSin
        val sy = (dx * p2x + dy * p2y + dz * p2z) / planetSin
        val r2 = sx * sx + sy * sy
        var cov = cover

        // Ring coordinates
        val tilt = 0.38f
        val ct = cos(tilt)
        val st = sin(tilt)
        val ux = sx * ct + sy * st
        val uy = -sx * st + sy * ct
        val rr = sqrt(ux * ux + (uy / 0.24f) * (uy / 0.24f))
        var ringA = 0f
        if (rr in 1.30f..2.20f) {
            val bands = 0.55f + 0.45f * sin(rr * 41f) * sin(rr * 13f + 1.3f)
            val gap = 1f - exp(-((rr - 1.72f) / 0.035f) * ((rr - 1.72f) / 0.035f))
            val edge = smoothstep(1.30f, 1.40f, rr) * (1f - smoothstep(2.05f, 2.20f, rr))
            ringA = (0.70f * bands * gap * edge).coerceIn(0f, 0.85f)
        }
        val ringR = lerp(planetA[0], 0.95f, 0.45f) * 0.85f
        val ringG = lerp(planetA[1], 0.92f, 0.45f) * 0.85f
        val ringB = lerp(planetA[2], 0.88f, 0.45f) * 0.85f
        val ringFront = uy < 0f

        // Back half of the ring, behind the planet
        if (ringA > 0f && !ringFront) {
            out[0] = lerp(out[0], ringR, ringA); out[1] = lerp(out[1], ringG, ringA); out[2] = lerp(out[2], ringB, ringA)
            cov = maxOf(cov, ringA)
        }

        val r = sqrt(r2)
        // Light from the upper left, a little in front
        val lx = -0.62f; val ly = 0.40f; val lz = 0.67f
        if (r < 1f) {
            val z = sqrt(1f - r2)
            val lambert = (sx * lx + sy * ly + z * lz).coerceAtLeast(0f)
            val light = smoothstep(-0.05f, 0.35f, sx * lx + sy * ly + z * lz)
            // Cloud bands along the latitude, a little warped
            val w = fbm(sx * 2.5f + 3f, sy * 2.5f, z * 2.5f, 3, 201) - 0.5f
            val lat = sy + 0.18f * w
            val bandT = 0.5f + 0.5f * sin(lat * 15f + 2.0f * fbm(sx * 1.5f, lat * 4f, 1.3f, 3, 203))
            val fine = 0.85f + 0.3f * fbm(sx * 7f, lat * 22f, z * 7f, 3, 207)
            var pr = lerp(planetB[0], planetA[0], bandT) * fine
            var pg = lerp(planetB[1], planetA[1], bandT) * fine
            var pb = lerp(planetB[2], planetA[2], bandT) * fine
            val shadeK = 0.035f + 1.05f * lambert * (0.4f + 0.6f * light)
            pr *= shadeK; pg *= shadeK; pb *= shadeK
            // Ring shadow: a thin dark stripe across the lit side
            val shadowBand = exp(-((uy + 0.02f) / 0.05f) * ((uy + 0.02f) / 0.05f)) * 0.45f
            pr *= 1f - shadowBand; pg *= 1f - shadowBand; pb *= 1f - shadowBand
            // Atmosphere rim on the lit side
            val rim = (1f - z).pow(3f) * (0.25f + 0.75f * light)
            pr += atmo[0] * rim * 0.8f; pg += atmo[1] * rim * 0.8f; pb += atmo[2] * rim * 0.8f
            val edge = 1f - smoothstep(0.985f, 1f, r)
            out[0] = lerp(out[0], pr, edge); out[1] = lerp(out[1], pg, edge); out[2] = lerp(out[2], pb, edge)
            cov = maxOf(cov, edge)
        } else {
            // Thin glow of the atmosphere around the disk, stronger on the lit side
            val litSide = (0.35f + 0.65f * ((sx * lx + sy * ly) / r).coerceAtLeast(0f))
            val g = exp(-(r - 1f) / 0.045f) * 0.45f * litSide
            out[0] += atmo[0] * g; out[1] += atmo[1] * g; out[2] += atmo[2] * g
        }

        // Front half of the ring, over the planet
        if (ringA > 0f && ringFront) {
            // The planet's shadow falls on the ring behind it (away from the light)
            val behind = r < 1.05f && (sx * lx + sy * ly) < 0f
            val k = if (behind) 0.25f else 1f
            out[0] = lerp(out[0], ringR * k, ringA); out[1] = lerp(out[1], ringG * k, ringA); out[2] = lerp(out[2], ringB * k, ringA)
            cov = maxOf(cov, ringA)
        }
        return cov
    }

    /**
     * Cloudy night: base gradient with a misty glow on the horizon, big soft domain-warped clouds (grey-blue mixing to
     * lavender, brighter near the horizon, with fine wisps) and dark storm clouds on top. The returned coverage is
     * high under the clouds, so the stars mostly show in the gaps.
     */
    private fun shadeStorm(dx: Float, dy: Float, dz: Float, out: FloatArray): Float {
        val dark = pal.ramp[0]
        val light = pal.ramp[1]
        val wisp = pal.ramp[2]
        val haze = pal.ramp[3]

        val up = smoothstep(-0.10f, 0.85f, dy)
        var r = lerp(pal.horizon[0], pal.zenith[0], up)
        var g = lerp(pal.horizon[1], pal.zenith[1], up)
        var b = lerp(pal.horizon[2], pal.zenith[2], up)
        val hb = (dy - 0.04f) / 0.14f
        val hz = exp(-hb * hb)
        r += haze[0] * hz * 0.55f
        g += haze[1] * hz * 0.55f
        b += haze[2] * hz * 0.55f
        if (dy < 0f) {
            val d = 1f - 0.55f * smoothstep(0f, 0.4f, -dy)
            r *= d; g *= d; b *= d
        }

        val px = dx * 1.05f + 11.3f
        val py = dy * 1.5f + 4.1f
        val pz = dz * 1.05f - 7.7f
        val qx = fbm(px + 1.7f, py + 9.2f, pz + 3.1f, 3, 11) - 0.5f
        val qy = fbm(px + 8.3f, py + 2.8f, pz + 5.5f, 3, 23) - 0.5f
        val qz = fbm(px + 4.2f, py + 6.6f, pz + 1.9f, 3, 37) - 0.5f
        val n = fbm(px + 2.2f * qx, py + 2.2f * qy, pz + 2.2f * qz, 5, 5)

        // Light clouds
        val cloud = smoothstep(0.46f, 0.68f, n)
        val hue = smoothstep(0.38f, 0.66f, fbm(px * 0.7f + 20f, py * 0.7f, pz * 0.7f - 10f, 3, 61))
        val lift = 0.80f + 0.35f * hz
        val amt = (cloud * strength).coerceIn(0f, 1f)
        r = lerp(r, lerp(light[0], pal.tint[0], hue) * lift, amt)
        g = lerp(g, lerp(light[1], pal.tint[1], hue) * lift, amt)
        b = lerp(b, lerp(light[2], pal.tint[2], hue) * lift, amt)

        // Fine wisps on the clouds
        val detail = (fbm(px * 2.6f, py * 2.6f, pz * 2.6f, 3, 41) - 0.5f) * 0.35f * cloud * strength
        r += wisp[0] * detail
        g += wisp[1] * detail
        b += wisp[2] * detail

        // Dark storm clouds (thinner near the horizon so the haze stays visible)
        var storm = smoothstep(0.56f, 0.74f, fbm(px * 0.9f - 5f + 1.5f * qx, py * 0.9f + 3f + 1.5f * qy, pz * 0.9f + 12f + 1.5f * qz, 4, 77))
        storm *= 0.35f + 0.65f * smoothstep(-0.05f, 0.35f, dy)
        val sAmt = storm * 0.80f * (strength + 0.3f).coerceAtMost(1f)
        r = lerp(r, dark[0], sAmt)
        g = lerp(g, dark[1], sAmt)
        b = lerp(b, dark[2], sAmt)

        out[0] = r; out[1] = g; out[2] = b
        var cover = (cloud * 0.55f + storm * 0.95f).coerceIn(0f, 1f)
        // The Milky Way shows between the clouds
        addMilkyWay(dx, dy, dz, out, (1f - cover) * smoothstep(-0.02f, 0.25f, dy))
        cover = applyPlanet(dx, dy, dz, out, cover)
        out[0] = out[0].coerceIn(0f, 1f)
        out[1] = out[1].coerceIn(0f, 1f)
        out[2] = out[2].coerceIn(0f, 1f)
        return cover
    }

    // ───────────────────────── Dome grid (static) ─────────────────────────
    private val cols = YAW + 1
    private val gridCount = cols * (PITCH + 1)

    private val gx = FloatArray(gridCount)
    private val gy = FloatArray(gridCount)
    private val gz = FloatArray(gridCount)
    private val gcol = IntArray(gridCount)

    private val cellCount = YAW * PITCH
    private val ccx = FloatArray(cellCount)
    private val ccy = FloatArray(cellCount)
    private val ccz = FloatArray(cellCount)
    private val flip = BooleanArray(cellCount)

    // Per-frame cache of rotated dome vertices
    private val tx = FloatArray(gridCount)
    private val ty = FloatArray(gridCount)
    private val tz = FloatArray(gridCount)
    private val stamp = IntArray(gridCount)
    private var frame = 0

    // ───────────────────────── Stars (static) ─────────────────────────
    private var starCount = 0
    private val sdx = FloatArray(MAX_STARS)
    private val sdy = FloatArray(MAX_STARS)
    private val sdz = FloatArray(MAX_STARS)
    private val srx = FloatArray(MAX_STARS)
    private val sry = FloatArray(MAX_STARS)
    private val srz = FloatArray(MAX_STARS)
    private val sux = FloatArray(MAX_STARS)
    private val suy = FloatArray(MAX_STARS)
    private val suz = FloatArray(MAX_STARS)
    private val sBright = FloatArray(MAX_STARS)
    private val sHalf = FloatArray(MAX_STARS)    // half size of the core quad, in radians
    private val sGlow = FloatArray(MAX_STARS)    // glow radius in radians, 0 = no glow
    private val sPhase = FloatArray(MAX_STARS)
    private val sFreq = FloatArray(MAX_STARS)
    private val sDim = FloatArray(MAX_STARS)     // how much the nebula behind it hides it
    private val sTint = Array(MAX_STARS) { FloatArray(3) }
    private val sBg = Array(MAX_STARS) { FloatArray(3) }
    /** For glow stars: the sky color at each of the 8 rim points, so the glow fades seamlessly into the nebula. */
    private val sRim = arrayOfNulls<IntArray>(MAX_STARS)

    private val rimCos = FloatArray(GLOW_RIM) { cos(it * 2.0 * PI / GLOW_RIM).toFloat() }
    private val rimSin = FloatArray(GLOW_RIM) { sin(it * 2.0 * PI / GLOW_RIM).toFloat() }

    val activeStars: Int
    /** Upper bound of vertices [emit] can write, to size buffers. */
    val maxVertices: Int

    init {
        buildDome()
        activeStars = buildStars()
        maxVertices = cellCount * 4 + activeStars * (4 + 16)
    }

    private fun buildDome() {
        val rgb = FloatArray(3)
        for (j in 0..PITCH) {
            val pitch = -PI / 2.0 + j * PI / PITCH
            val cp = cos(pitch).toFloat()
            val sp = sin(pitch).toFloat()
            for (i in 0..YAW) {
                val yaw = i * 2.0 * PI / YAW
                val idx = j * cols + i
                gx[idx] = cp * sin(yaw).toFloat()
                gy[idx] = sp
                gz[idx] = cp * cos(yaw).toFloat()
                shade(gx[idx], gy[idx], gz[idx], rgb)
                gcol[idx] = packColor(rgb[0], rgb[1], rgb[2])
            }
        }
        for (j in 0 until PITCH) {
            for (i in 0 until YAW) {
                val cell = j * YAW + i
                val a = j * cols + i
                val b = a + 1
                val c = b + cols
                val d = a + cols
                var cx = gx[a] + gx[b] + gx[c] + gx[d]
                var cy = gy[a] + gy[b] + gy[c] + gy[d]
                var cz = gz[a] + gz[b] + gz[c] + gz[d]
                val len = sqrt(cx * cx + cy * cy + cz * cz).coerceAtLeast(1e-6f)
                cx /= len; cy /= len; cz /= len
                ccx[cell] = cx; ccy[cell] = cy; ccz[cell] = cz

                // The camera is inside the sphere: a quad faces it when its normal points back to the center
                val e1x = gx[b] - gx[a]; val e1y = gy[b] - gy[a]; val e1z = gz[b] - gz[a]
                val e2x = gx[c] - gx[a]; val e2y = gy[c] - gy[a]; val e2z = gz[c] - gz[a]
                val nx = e1y * e2z - e1z * e2y
                val ny = e1z * e2x - e1x * e2z
                val nz = e1x * e2y - e1y * e2x
                flip[cell] = nx * gx[a] + ny * gy[a] + nz * gz[a] > 0f
            }
        }
    }

    private fun buildStars(): Int {
        val total = (MAX_STARS * (starPercent.coerceIn(0, 100) / 100f)).toInt().coerceIn(0, MAX_STARS)
        val rng = Random(0x5EEDL)
        val rgb = FloatArray(3)
        var made = 0
        var tries = 0
        while (made < total && tries < MAX_STARS * 3) {
            tries++
            // Uniform direction on the sphere
            val z = rng.nextFloat() * 2f - 1f
            val phi = rng.nextFloat() * 2f * PI.toFloat()
            val rxy = sqrt(1f - z * z)
            val dx = rxy * cos(phi)
            val dy = z
            val dz = rxy * sin(phi)
            val b = rng.nextFloat().pow(5f)
            val temp = rng.nextFloat()
            val ph = rng.nextFloat() * 6.2831855f
            val fr = 1.2f + rng.nextFloat() * 3.2f
            val shade = 0.92f + rng.nextFloat() * 0.08f
            if (dy < -0.05f) continue // nobody sees these
            if (onPlanet(dx, dy, dz)) continue

            val s = made++
            sdx[s] = dx; sdy[s] = dy; sdz[s] = dz

            // Tangent basis: r = h x d, u = r x d  (so that r x u = -d and the quad faces the camera)
            val hx = if (kotlin.math.abs(dy) < 0.99f) 0f else 1f
            val hy = if (kotlin.math.abs(dy) < 0.99f) 1f else 0f
            var rx = hy * dz
            var ry = -hx * dz
            var rz = hx * dy - hy * dx
            val rl = sqrt(rx * rx + ry * ry + rz * rz).coerceAtLeast(1e-6f)
            rx /= rl; ry /= rl; rz /= rl
            srx[s] = rx; sry[s] = ry; srz[s] = rz
            sux[s] = ry * dz - rz * dy
            suy[s] = rz * dx - rx * dz
            suz[s] = rx * dy - ry * dx

            sBright[s] = b
            val root = sqrt(b)
            sHalf[s] = 0.0007f + 0.0026f * root
            sGlow[s] = if (b > GLOW_MIN_BRIGHTNESS) 0.010f + 0.020f * b else 0f
            sPhase[s] = ph
            sFreq[s] = fr
            when {
                temp < 0.25f -> { sTint[s][0] = 0.70f; sTint[s][1] = 0.82f; sTint[s][2] = 1.00f }
                temp < 0.75f -> { sTint[s][0] = shade; sTint[s][1] = shade; sTint[s][2] = shade }
                else -> { sTint[s][0] = 1.00f; sTint[s][1] = 0.94f; sTint[s][2] = 0.84f }
            }
            sDim[s] = 1f - (if (pal.storm) 0.9f else 0.75f) * shade(dx, dy, dz, rgb)
            sBg[s][0] = rgb[0]; sBg[s][1] = rgb[1]; sBg[s][2] = rgb[2]
            if (sGlow[s] > 0f) {
                val g = sGlow[s]
                val rim = IntArray(GLOW_RIM)
                for (k in 0 until GLOW_RIM) {
                    var ox = dx + (rimCos[k] * srx[s] + rimSin[k] * sux[s]) * g
                    var oy = dy + (rimCos[k] * sry[s] + rimSin[k] * suy[s]) * g
                    var oz = dz + (rimCos[k] * srz[s] + rimSin[k] * suz[s]) * g
                    val l = sqrt(ox * ox + oy * oy + oz * oz)
                    ox /= l; oy /= l; oz /= l
                    shade(ox, oy, oz, rgb)
                    rim[k] = packColor(rgb[0], rgb[1], rgb[2])
                }
                sRim[s] = rim
            }
        }
        starCount = made
        return made
    }

    // ───────────────────────── Per-frame geometry ─────────────────────────
    /**
     * Writes the visible part of the sky as quads (4 vertices each).
     *
     * @param rot the view rotation as the images of the x, y and z axes (9 numbers: x image, y image, z image);
     *            the identity when vertices are camera-relative and the game applies the rotation itself.
     * @param radius distance of the dome from the camera.
     * @param fx,fy,fz where the camera looks (unit vector, in the same space as the dome directions).
     * @param cosCut a direction is skipped when its cosine to the look direction is below this.
     * @param timeSec seconds, drives the twinkle.
     * @param minY directions below this height (y of the unit sphere) are skipped; 0 = only the part above the horizon.
     */
    fun emit(
        sink: Sink,
        rot: FloatArray,
        radius: Float,
        fx: Float, fy: Float, fz: Float,
        cosCut: Float,
        timeSec: Float,
        twinkle: Boolean,
        minY: Float = -2f,
        planeH: Float = Float.NaN,
        dome: Boolean = true,
        stars: Boolean = true,
    ) {
        frame++
        val plane = !planeH.isNaN()
        val r0 = rot[0]; val r1 = rot[1]; val r2 = rot[2]
        val r3 = rot[3]; val r4 = rot[4]; val r5 = rot[5]
        val r6 = rot[6]; val r7 = rot[7]; val r8 = rot[8]

        // ── Dome ──
        if (dome) for (j in 0 until PITCH) {
            for (i in 0 until YAW) {
                val cell = j * YAW + i
                if (ccy[cell] < minY) continue
                if (ccx[cell] * fx + ccy[cell] * fy + ccz[cell] * fz < cosCut) continue
                val a = j * cols + i
                val b = a + 1
                val c = b + cols
                val d = a + cols
                val rA = if (plane) planeRadius(gy[a], planeH, radius) else radius
                val rB = if (plane) planeRadius(gy[b], planeH, radius) else radius
                val rC = if (plane) planeRadius(gy[c], planeH, radius) else radius
                val rD = if (plane) planeRadius(gy[d], planeH, radius) else radius
                if (flip[cell]) {
                    domeVertex(sink, a, r0, r1, r2, r3, r4, r5, r6, r7, r8, rA)
                    domeVertex(sink, d, r0, r1, r2, r3, r4, r5, r6, r7, r8, rD)
                    domeVertex(sink, c, r0, r1, r2, r3, r4, r5, r6, r7, r8, rC)
                    domeVertex(sink, b, r0, r1, r2, r3, r4, r5, r6, r7, r8, rB)
                } else {
                    domeVertex(sink, a, r0, r1, r2, r3, r4, r5, r6, r7, r8, rA)
                    domeVertex(sink, b, r0, r1, r2, r3, r4, r5, r6, r7, r8, rB)
                    domeVertex(sink, c, r0, r1, r2, r3, r4, r5, r6, r7, r8, rC)
                    domeVertex(sink, d, r0, r1, r2, r3, r4, r5, r6, r7, r8, rD)
                }
            }
        }

        // ── Stars ──
        if (stars) for (s in 0 until starCount) {
            if (sdy[s] < minY) continue
            if (sdx[s] * fx + sdy[s] * fy + sdz[s] * fz < cosCut) continue
            val sr = if (plane) planeRadius(sdy[s], planeH, radius) else radius
            drawStar(sink, rot, s, sr, timeSec, twinkle)
        }
    }

    /**
     * The dome with texture coordinates into the baked sky picture (u = yaw / 360°, v = 0 at the zenith), same culling
     * and indoor plane as [emit]. The colors come from the picture, so this is all there is to the dome.
     */
    fun emitDomeUv(
        sink: UvSink,
        rot: FloatArray,
        radius: Float,
        fx: Float, fy: Float, fz: Float,
        cosCut: Float,
        planeH: Float = Float.NaN,
    ) {
        val plane = !planeH.isNaN()
        val r0 = rot[0]; val r1 = rot[1]; val r2 = rot[2]
        val r3 = rot[3]; val r4 = rot[4]; val r5 = rot[5]
        val r6 = rot[6]; val r7 = rot[7]; val r8 = rot[8]
        for (j in 0 until PITCH) {
            for (i in 0 until YAW) {
                val cell = j * YAW + i
                if (ccx[cell] * fx + ccy[cell] * fy + ccz[cell] * fz < cosCut) continue
                val a = j * cols + i
                val b = a + 1
                val c = b + cols
                val d = a + cols
                val order = if (flip[cell]) intArrayOf(a, d, c, b) else intArrayOf(a, b, c, d)
                for (idx in order) {
                    val rr = if (plane) planeRadius(gy[idx], planeH, radius) else radius
                    val x = gx[idx]; val y = gy[idx]; val z = gz[idx]
                    val col = idx % cols
                    val row = idx / cols
                    sink.vertex(
                        (r0 * x + r3 * y + r6 * z) * rr,
                        (r1 * x + r4 * y + r7 * z) * rr,
                        (r2 * x + r5 * y + r8 * z) * rr,
                        col.toFloat() / YAW,
                        1f - row.toFloat() / PITCH,
                    )
                }
            }
        }
    }

    /**
     * Bakes the whole sky into an equirectangular picture of [w] x [h] (row 0 = zenith), per pixel: nebula, Milky Way,
     * planet and a dense field of faint stars (the bright, twinkling stars stay geometry on top). Slow (a second or
     * two), so it runs off the main thread; it stops early (null) when [cancelled] says so.
     */
    fun bake(w: Int, h: Int, cancelled: () -> Boolean): IntArray? {
        val out = IntArray(w * h)
        val rgb = FloatArray(3)
        val twoPi = (2 * PI).toFloat()
        val starAmount = starPercent.coerceIn(0, 100) / 100f
        for (y in 0 until h) {
            if (y and 15 == 0 && cancelled()) return null
            val pitch = (PI / 2 - (y + 0.5) / h * PI).toFloat()
            val cp = cos(pitch)
            val sp = sin(pitch)
            for (x in 0 until w) {
                val yaw = (x + 0.5f) / w * twoPi
                val dx = cp * sin(yaw)
                val dz = cp * cos(yaw)
                val cover = shade(dx, sp, dz, rgb)
                // Faint background stars: fewer per pixel near the poles (pixels are smaller there), many more in the
                // Milky Way, hidden by clouds and the planet
                if (starAmount > 0f && sp > -0.1f) {
                    val hsh = hash3(x, y, 7, 0x51A7)
                    val density = (0.0035f + 0.030f * mwBand(dx, sp, dz)) * cp * starAmount
                    if (hsh < density) {
                        val br = hash3(x, y, 9, 0x51A7).pow(4f) * 0.85f + 0.10f
                        val vis = br * (1f - cover) * smoothstep(-0.1f, 0.08f, sp)
                        val t = hash3(x, y, 11, 0x51A7)
                        val tr = if (t < 0.3f) 0.75f else if (t > 0.8f) 1f else 0.92f
                        val tb = if (t < 0.3f) 1f else if (t > 0.8f) 0.80f else 0.95f
                        rgb[0] = (rgb[0] + tr * vis).coerceIn(0f, 1f)
                        rgb[1] = (rgb[1] + 0.9f * vis).coerceIn(0f, 1f)
                        rgb[2] = (rgb[2] + tb * vis).coerceIn(0f, 1f)
                    }
                }
                out[y * w + x] = packColor(rgb[0], rgb[1], rgb[2])
            }
        }
        return out
    }

    /**
     * Distance along a direction with height [dirY] (unit sphere) to a horizontal plane [planeH] blocks above the
     * camera, never further than [maxR] (so the horizon joins the far sphere seamlessly).
     */
    private fun planeRadius(dirY: Float, planeH: Float, maxR: Float): Float =
        if (dirY > 1e-4f) (planeH / dirY).coerceAtMost(maxR) else maxR

    /** Color of the haze (the sky a little above the horizon, a bit brighter), as r, g, b. */
    val hazeRgb: FloatArray = run {
        val rgb = FloatArray(3)
        val sum = FloatArray(3)
        val n = 32
        for (k in 0 until n) {
            val yaw = k * 2.0 * PI / n
            val dy = 0.06f
            val c = sqrt(1f - dy * dy)
            shade(c * sin(yaw).toFloat(), dy, c * cos(yaw).toFloat(), rgb)
            sum[0] += rgb[0]; sum[1] += rgb[1]; sum[2] += rgb[2]
        }
        floatArrayOf(
            (sum[0] / n * 1.15f).coerceIn(0f, 1f),
            (sum[1] / n * 1.15f).coerceIn(0f, 1f),
            (sum[2] / n * 1.15f).coerceIn(0f, 1f),
        )
    }

    /**
     * One see-through haze layer: a horizontal plane [planeH] blocks above the camera (only the part above the
     * horizon, half the dome resolution), colored [hazeRgb]. Its alpha grows when you look at it at a grazing angle,
     * like looking through a slab of fog: [alpha0] straight up, much more towards the horizon. Returns quads written.
     */
    fun emitHaze(
        sink: Sink,
        rot: FloatArray,
        planeH: Float,
        maxR: Float,
        fx: Float, fy: Float, fz: Float,
        cosCut: Float,
        alpha0: Float,
        rgb: FloatArray = hazeRgb,
    ): Int {
        val r0 = rot[0]; val r1 = rot[1]; val r2 = rot[2]
        val r3 = rot[3]; val r4 = rot[4]; val r5 = rot[5]
        val r6 = rot[6]; val r7 = rot[7]; val r8 = rot[8]
        val keep = 1f - alpha0.coerceIn(0f, 0.99f)
        val lnKeep = kotlin.math.ln(keep)
        var quads = 0
        var j = PITCH / 2
        while (j + 2 <= PITCH) {
            var i = 0
            while (i + 2 <= YAW) {
                val a = j * cols + i
                val b = a + 2
                val c = b + 2 * cols
                val d = a + 2 * cols
                val center = (j + 1) * cols + (i + 1)
                if (gx[center] * fx + gy[center] * fy + gz[center] * fz >= cosCut) {
                    for (idx in intArrayOf(a, b, c, d)) {
                        val dyv = gy[idx]
                        val rr = planeRadius(dyv, planeH, maxR)
                        // alpha = 1 - keep^(1/sin(elevation)): thicker fog at grazing angles
                        val alpha = 1f - exp(lnKeep / dyv.coerceAtLeast(0.04f))
                        val x = gx[idx]; val y = gy[idx]; val z = gz[idx]
                        sink.vertex(
                            (r0 * x + r3 * y + r6 * z) * rr,
                            (r1 * x + r4 * y + r7 * z) * rr,
                            (r2 * x + r5 * y + r8 * z) * rr,
                            packColorA(rgb[0], rgb[1], rgb[2], alpha),
                        )
                    }
                    quads++
                }
                i += 2
            }
            j += 2
        }
        return quads
    }

    private fun drawStar(sink: Sink, rot: FloatArray, s: Int, sr: Float, timeSec: Float, twinkle: Boolean) {
        val r0 = rot[0]; val r1 = rot[1]; val r2 = rot[2]
        val r3 = rot[3]; val r4 = rot[4]; val r5 = rot[5]
        val r6 = rot[6]; val r7 = rot[7]; val r8 = rot[8]
        val tw = if (twinkle) 0.35f else 0f
        val b = sBright[s]
        val flicker = 1f - tw + tw * (0.5f + 0.5f * sin(timeSec * sFreq[s] + sPhase[s]))
        val intensity = ((0.30f + 0.70f * sqrt(b)) * sDim[s] * flicker).coerceIn(0f, 1f)
        val tint = sTint[s]
        val bg = sBg[s]
        val dxs = sdx[s]; val dys = sdy[s]; val dzs = sdz[s]
        val rx = srx[s]; val ry = sry[s]; val rz = srz[s]
        val ux = sux[s]; val uy = suy[s]; val uz = suz[s]
        val glowR = sr * 0.995f
        val coreR = sr * 0.990f

        // Glow of the bright stars: 4 quads fanning out from the center, fading into the sky color
        val glow = sGlow[s]
        if (glow > 0f) {
            val center = packColor(
                lerp(bg[0], tint[0], intensity * 0.55f),
                lerp(bg[1], tint[1], intensity * 0.55f),
                lerp(bg[2], tint[2], intensity * 0.55f),
            )
            val rimColors = sRim[s]!!
            for (q in 0 until 4) {
                starVertex(sink, dxs, dys, dzs, glowR, center, r0, r1, r2, r3, r4, r5, r6, r7, r8)
                for (k in 0..2) {
                    val rim = (q * 2 + k) % GLOW_RIM
                    val ox = (rimCos[rim] * rx + rimSin[rim] * ux) * glow
                    val oy = (rimCos[rim] * ry + rimSin[rim] * uy) * glow
                    val oz = (rimCos[rim] * rz + rimSin[rim] * uz) * glow
                    starVertex(sink, dxs + ox, dys + oy, dzs + oz, glowR, rimColors[rim], r0, r1, r2, r3, r4, r5, r6, r7, r8)
                }
            }
        }

        // Core: a small square in front of the glow
        val h = sHalf[s]
        val core = packColor(
            lerp(bg[0], tint[0], intensity),
            lerp(bg[1], tint[1], intensity),
            lerp(bg[2], tint[2], intensity),
        )
        starVertex(sink, dxs + (-rx - ux) * h, dys + (-ry - uy) * h, dzs + (-rz - uz) * h, coreR, core, r0, r1, r2, r3, r4, r5, r6, r7, r8)
        starVertex(sink, dxs + (rx - ux) * h, dys + (ry - uy) * h, dzs + (rz - uz) * h, coreR, core, r0, r1, r2, r3, r4, r5, r6, r7, r8)
        starVertex(sink, dxs + (rx + ux) * h, dys + (ry + uy) * h, dzs + (rz + uz) * h, coreR, core, r0, r1, r2, r3, r4, r5, r6, r7, r8)
        starVertex(sink, dxs + (-rx + ux) * h, dys + (-ry + uy) * h, dzs + (-rz + uz) * h, coreR, core, r0, r1, r2, r3, r4, r5, r6, r7, r8)
    }

    private fun domeVertex(
        sink: Sink, idx: Int,
        r0: Float, r1: Float, r2: Float, r3: Float, r4: Float, r5: Float, r6: Float, r7: Float, r8: Float,
        radius: Float,
    ) {
        if (stamp[idx] != frame) {
            stamp[idx] = frame
            val x = gx[idx]; val y = gy[idx]; val z = gz[idx]
            tx[idx] = r0 * x + r3 * y + r6 * z
            ty[idx] = r1 * x + r4 * y + r7 * z
            tz[idx] = r2 * x + r5 * y + r8 * z
        }
        sink.vertex(tx[idx] * radius, ty[idx] * radius, tz[idx] * radius, gcol[idx])
    }

    private fun starVertex(
        sink: Sink, x: Float, y: Float, z: Float, radius: Float, argb: Int,
        r0: Float, r1: Float, r2: Float, r3: Float, r4: Float, r5: Float, r6: Float, r7: Float, r8: Float,
    ) {
        sink.vertex(
            (r0 * x + r3 * y + r6 * z) * radius,
            (r1 * x + r4 * y + r7 * z) * radius,
            (r2 * x + r5 * y + r8 * z) * radius,
            argb,
        )
    }
}
