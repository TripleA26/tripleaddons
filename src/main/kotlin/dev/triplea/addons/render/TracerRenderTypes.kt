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
import java.util.Optional

/**
 * Line render type that ignores depth (always visible).
 *
 * Minecraft 26.3 moved the pipeline classes (RenderPipeline, ColorTargetState, BlendFunction) from
 * `com.mojang.blaze3d.pipeline` to `com.mojang.renderpearl.api.pipeline`. To keep ONE jar that works on 26.2 and
 * 26.3, this file never names those classes: it finds them by name at startup (either package) and calls the
 * builder through reflection. If anything about it is different in some future version, [LINES] stays null,
 * the tracer line is simply not drawn (the rest of the mod keeps working) and the reason goes to the log.
 */
object TracerRenderTypes {

    private val PACKAGES = listOf("com.mojang.renderpearl.api.pipeline", "com.mojang.blaze3d.pipeline")

    /** null until [init] succeeded. */
    @Volatile
    var LINES: RenderType? = null
        private set

    fun init() {
        try {
            LINES = build()
        } catch (t: Throwable) {
            System.err.println("[TripleAddons] Could not create the bat line render type, the line will not be drawn: $t")
        }
    }

    private fun pipelineClass(simpleName: String): Class<*> {
        val loader = TracerRenderTypes::class.java.classLoader
        for (pkg in PACKAGES) {
            try {
                return Class.forName("$pkg.$simpleName", false, loader)
            } catch (_: ClassNotFoundException) {
                // try the next package
            }
        }
        throw ClassNotFoundException(simpleName)
    }

    private fun Class<*>.method(name: String, accept: (Array<Class<*>>) -> Boolean): Method =
        methods.first { it.name == name && accept(it.parameterTypes) }.also { it.trySetAccessible() }

    private fun build(): RenderType {
        val pipelineCls = pipelineClass("RenderPipeline")
        val blendCls = pipelineClass("BlendFunction")
        val targetCls = pipelineClass("ColorTargetState")

        // RenderPipeline.builder(Snippet...)   (the snippet comes from RenderPipelines.LINES_SNIPPET)
        val snippet = RenderPipelines::class.java.getField("LINES_SNIPPET").get(null)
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
            Identifier.fromNamespaceAndPath(TripleAddons.MOD_ID, "pipeline/tracer_lines"),
        )

        // withColorTargetState(new ColorTargetState(BlendFunction.TRANSLUCENT))
        val translucent = blendCls.getField("TRANSLUCENT").get(null)
        val targetState = targetCls.getConstructor(blendCls).newInstance(translucent)
        call("withColorTargetState", { it.size == 1 && it[0] == targetCls }, targetState)

        // withDepthStencilState(Optional.empty()) = ignore depth, so it shows through walls
        call("withDepthStencilState", { it.size == 1 && it[0] == Optional::class.java }, Optional.empty<Any>())

        val pipeline = builder.javaClass.method("build") { it.isEmpty() }.invoke(builder)!!

        // RenderPipelines.register(pipeline)
        val registered = RenderPipelines::class.java
            .method("register") { it.size == 1 && it[0] == pipelineCls }
            .invoke(null, pipeline)!!

        // RenderSetup.builder(pipeline).createRenderSetup()
        val setupBuilder = RenderSetup::class.java
            .method("builder") { it.size == 1 && it[0] == pipelineCls }
            .invoke(null, registered) as RenderSetup.RenderSetupBuilder

        return RenderType.create("TRIPLEA_TRACER_LINES", setupBuilder.createRenderSetup())
    }
}
