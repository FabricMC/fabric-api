/*
 * Copyright (c) 2016, 2017, 2018, 2019 FabricMC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package net.fabricmc.fabric.mixin.client.indigo.renderer;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.renderer.pipeline.RenderPipelines;

@Mixin(RenderPipelines.class)
abstract class RenderPipelinesMixin {
	@Inject(method = "lambda$terrain$0(Lnet/minecraft/client/renderer/pipeline/RenderPipelines$TerrainParameters;Lnet/minecraft/client/renderer/pipeline/RenderPipelines$TerrainParameters;)Lcom/mojang/blaze3d/pipeline/RenderPipeline;", at = @At(value = "INVOKE", target = "net/minecraft/client/renderer/pipeline/variant/TerrainRenderPipelineVariant.name()Ljava/lang/String;"))
	private static void defineExtendedTerrainVertexColors(CallbackInfoReturnable<RenderPipeline> cir, @Local(name = "builder") RenderPipeline.Builder builder) {
		builder.withShaderDefine("C_EXTENDED_TERRAIN_VERTEX_COLORS");
	}
}
