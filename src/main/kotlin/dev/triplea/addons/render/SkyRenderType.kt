/*
 * Adapted from NoammAddons
 * Copyright (c) 2026, Noamm9 and contributors
 * under the GPL-3.0 license https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/LICENSE
 * https://github.com/Noamm9/NoammAddons/blob/5afbf38b186b10158a4db1812f062a8d1858a5b5/src/main/kotlin/com/github/noamm9/utils/render/world/NoammRenderTypes.kt
 *
 * Modified by TripleA26, 2026
 */
package dev.triplea.addons.render

import dev.triplea.addons.TripleAddons
import net.minecraft.client.renderer.RenderPipelines
import net.minecraft.client.renderer.rendertype.RenderSetup
import net.minecraft.client.renderer.rendertype.RenderType
import net.minecraft.resources.Identifier
import java.lang.reflect.Method

/**
 * Render type of the astral sky: plain colored quads (position + color), no fog, depth tested, no culling.
 * [HAZE] is the same with alpha blending (and no depth writes) for the haze layers of the indoor sky.
 * It is built from DEBUG_FILLED_SNIPPET + POSITION_COLOR + QUADS.
 * Inside the Dungeon Hub / dungeons the sky becomes a flat plane under the roof (see AstralSky): depth testing keeps
 * everything below it in front and hides the roof above it.
 *
 * Like [TracerRenderTypes], it never names the pipeline classes: Minecraft 26.3 moved them to another package, so
 * they are looked up by name in either package and called through reflection. That keeps ONE jar for 26.2 and 26.3.
 * If anything differs in some version, [QUADS] stays null, [error] says why, and the sky is simply not drawn.
 */
object SkyRenderType {

    private val PIPELINE_PACKAGES = listOf("com.mojang.renderpearl.api.pipeline", "com.mojang.blaze3d.pipeline")
    private val TOPOLOGY_CLASSES = listOf(
        "com.mojang.renderpearl.api.pipeline.PrimitiveTopology",
        "com.mojang.blaze3d.PrimitiveTopology",
        "com.mojang.blaze3d.pipeline.PrimitiveTopology",
        "com.mojang.blaze3d.vertex.PrimitiveTopology",
    )

    @Volatile
    var QUADS: RenderType? = null
        private set

    @Volatile
    var error: String? = null
        private set

    /** Same quads with alpha blending, for the haze layers under the indoor sky. Null = no haze (the sky still draws). */
    @Volatile
    var HAZE: RenderType? = null
        private set

    @Volatile
    var hazeInfo: String = "not built"
        private set

    /** Where the baked sky picture (equirectangular) is registered in the texture manager. See [SkyTexture]. */
    val SKY_TEXTURE: Identifier = Identifier.fromNamespaceAndPath(TripleAddons.MOD_ID, "astral/sky")

    /**
     * Textured quads (position + uv + color, vanilla's position_tex_color shader, the same as the End sky) sampling
     * [SKY_TEXTURE]: the sky as a full-resolution picture instead of one color per dome vertex. Null = not available
     * in this version, the colored dome is used.
     */
    @Volatile
    var TEXTURED: RenderType? = null
        private set

    @Volatile
    var texturedInfo: String = "not built"
        private set

    fun init() {
        try {
            TEXTURED = build(false, textured = true)
            texturedInfo = "ok"
        } catch (t: Throwable) {
            texturedInfo = "failed: $t"
            System.err.println("[TripleAddons] Could not create the textured astral sky render type, using the colored one: $t")
        }
        try {
            QUADS = build(false)
        } catch (t: Throwable) {
            error = t.toString()
            System.err.println("[TripleAddons] Could not create the astral sky render type, the sky will not be drawn: $t")
        }
        try {
            HAZE = build(true)
        } catch (t: Throwable) {
            hazeInfo = "failed: $t"
            System.err.println("[TripleAddons] Could not create the astral haze render type, no haze: $t")
        }
    }

    private fun findClass(names: List<String>): Class<*> {
        val loader = SkyRenderType::class.java.classLoader
        for (name in names) {
            try {
                return Class.forName(name, false, loader)
            } catch (_: ClassNotFoundException) {
                // try the next one
            }
        }
        throw ClassNotFoundException(names.joinToString(" | "))
    }

    private fun Class<*>.method(name: String, accept: (Array<Class<*>>) -> Boolean): Method =
        methods.first { it.name == name && accept(it.parameterTypes) }.also { it.trySetAccessible() }

    private fun build(translucent: Boolean, textured: Boolean = false): RenderType {
        val pipelineCls = findClass(PIPELINE_PACKAGES.map { "$it.RenderPipeline" })
        val targetCls = findClass(PIPELINE_PACKAGES.map { "$it.ColorTargetState" })
        val topologyCls = findClass(TOPOLOGY_CLASSES)
        val formatsCls = Class.forName("com.mojang.blaze3d.vertex.DefaultVertexFormat", false, SkyRenderType::class.java.classLoader)

        // RenderPipeline.builder(RenderPipelines.DEBUG_FILLED_SNIPPET)
        val snippet = RenderPipelines::class.java.getField("DEBUG_FILLED_SNIPPET").get(null)
        val builderMethod = pipelineCls.method("builder") { it.size == 1 }
        val builderArg: Any = if (builderMethod.parameterTypes[0].isArray) {
            java.lang.reflect.Array.newInstance(builderMethod.parameterTypes[0].componentType, 1).also {
                java.lang.reflect.Array.set(it, 0, snippet)
            }
        } else snippet
        val builder = builderMethod.invoke(null, builderArg)!!

        fun call(name: String, accept: (Array<Class<*>>) -> Boolean, vararg args: Any?) {
            builder.javaClass.method(name, accept).invoke(builder, *args)
        }

        call(
            "withLocation", { it.size == 1 && it[0] == Identifier::class.java },
            Identifier.fromNamespaceAndPath(
                TripleAddons.MOD_ID,
                when {
                    textured -> "pipeline/astral_sky_textured"
                    translucent -> "pipeline/astral_haze"
                    else -> "pipeline/astral_sky"
                },
            ),
        )

        if (textured) {
            // Like vanilla's END_SKY: position_tex_color shaders and the Sampler0 bind group
            call("withVertexShader", { it.size == 1 && it[0] == String::class.java }, "core/position_tex_color")
            call("withFragmentShader", { it.size == 1 && it[0] == String::class.java }, "core/position_tex_color")
            val layouts = Class.forName("net.minecraft.client.renderer.BindGroupLayouts", true, SkyRenderType::class.java.classLoader)
            val sampler0 = layouts.getField("SAMPLER0").get(null)
            call("withBindGroupLayout", { it.size == 1 && it[0].isInstance(sampler0) }, sampler0)
        }

        // withVertexBinding(0, DefaultVertexFormat.POSITION_COLOR / POSITION_TEX_COLOR)
        val format = formatsCls.getField(if (textured) "POSITION_TEX_COLOR" else "POSITION_COLOR").get(null)
        call("withVertexBinding", { it.size == 2 && it[0] == Int::class.javaPrimitiveType }, 0, format)

        // withPrimitiveTopology(PrimitiveTopology.QUADS)
        val quads = topologyCls.enumConstants.first { (it as Enum<*>).name == "QUADS" }
        call("withPrimitiveTopology", { it.size == 1 && it[0] == topologyCls }, quads)

        // Nice to have, each one skipped if this Minecraft version doesn't have it:
        // no culling (the quads are seen from inside the sphere) and an opaque color target (no blending needed)
        try {
            call("withCull", { it.size == 1 && it[0] == java.lang.Boolean.TYPE }, false)
        } catch (_: Throwable) {
        }
        if (!translucent) {
            try {
                val opaque = targetCls.getField("DEFAULT").get(null)
                call("withColorTargetState", { it.size == 1 && it[0] == targetCls }, opaque)
            } catch (_: Throwable) {
            }
        } else {
            hazeInfo = if (setTranslucent(builder, targetCls)) "translucent (blend set)" else "translucent (snippet default blend)"
            // The haze must not hide what is behind it from later layers
            try {
                call("withDepthWrite", { it.size == 1 && it[0] == java.lang.Boolean.TYPE }, false)
            } catch (_: Throwable) {
            }
        }

        val pipeline = builder.javaClass.method("build") { it.isEmpty() }.invoke(builder)!!

        // RenderPipelines.register(pipeline)
        val registered = RenderPipelines::class.java
            .method("register") { it.size == 1 && it[0] == pipelineCls }
            .invoke(null, pipeline)!!

        // RenderSetup.builder(pipeline).createRenderSetup()
        val setupBuilder = RenderSetup::class.java
            .method("builder") { it.size == 1 && it[0] == pipelineCls }
            .invoke(null, registered) as RenderSetup.RenderSetupBuilder
        if (textured) setupBuilder.withTexture("Sampler0", SKY_TEXTURE)

        val name = when {
            textured -> "TRIPLEA_ASTRAL_SKY_TEXTURED"
            translucent -> "TRIPLEA_ASTRAL_HAZE"
            else -> "TRIPLEA_ASTRAL_SKY"
        }
        return RenderType.create(name, setupBuilder.createRenderSetup())
    }

    /**
     * Asks for normal alpha blending (BlendFunction.TRANSLUCENT). The filled-box snippet is normally translucent
     * already; this only makes it explicit, trying the APIs of several versions. False = left as the snippet has it.
     */
    private fun setTranslucent(builder: Any, targetCls: Class<*>): Boolean {
        val blendCls = try {
            findClass(PIPELINE_PACKAGES.map { "$it.BlendFunction" } + "com.mojang.blaze3d.platform.BlendFunction")
        } catch (_: Throwable) {
            return false
        }
        var blend: Any? = null
        try {
            blend = blendCls.getField("TRANSLUCENT").get(null)
        } catch (_: Throwable) {
        }
        if (blend == null) return false

        // Older builders: withBlend(BlendFunction)
        try {
            builder.javaClass.method("withBlend") { it.size == 1 && it[0] == blendCls }.invoke(builder, blend)
            return true
        } catch (_: Throwable) {
        }

        // Newer builders: withColorTargetState(new ColorTargetState(blend, writeMask))
        var writeMask = 15
        try {
            val def = targetCls.getField("DEFAULT").get(null)
            val m = targetCls.methods.firstOrNull {
                it.parameterCount == 0 && it.returnType == Int::class.javaPrimitiveType && it.name != "hashCode"
            }
            val v = m?.invoke(def)
            if (v is Int) writeMask = v
        } catch (_: Throwable) {
        }
        val intType = Int::class.javaPrimitiveType
        for (ctor in targetCls.constructors) {
            val p = ctor.parameterTypes
            val args: Array<Any?>? = when {
                p.size == 1 && p[0] == blendCls -> arrayOf(blend)
                p.size == 1 && p[0] == java.util.Optional::class.java -> arrayOf(java.util.Optional.of(blend))
                p.size == 2 && p[0] == blendCls && p[1] == intType -> arrayOf(blend, writeMask)
                p.size == 2 && p[0] == java.util.Optional::class.java && p[1] == intType -> arrayOf(java.util.Optional.of(blend), writeMask)
                else -> null
            }
            if (args == null) continue
            try {
                val state = ctor.newInstance(*args)
                builder.javaClass.method("withColorTargetState") { it.size == 1 && it[0] == targetCls }.invoke(builder, state)
                return true
            } catch (_: Throwable) {
            }
        }
        return false
    }
}
