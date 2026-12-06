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

package net.fabricmc.fabric.impl.client.indigo.renderer.render;

import java.util.function.Function;

import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.SectionBufferBuilder;

import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ARGB;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.level.block.state.BlockState;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.ShadeMode;
import net.fabricmc.fabric.api.client.renderer.v1.render.ExtraLightCoordsUtil;
import net.fabricmc.fabric.impl.client.indigo.renderer.mesh.EncodingFormat;
import net.fabricmc.fabric.impl.client.indigo.renderer.mesh.MutableQuadViewImpl;

public class TerrainAltModelBlockRendererImpl extends AltModelBlockRendererImpl {
	private final Function<ChunkSectionLayer, SectionBufferBuilder> bufferBuilderFunc;

	private final QuadInstance quadInstance = new QuadInstance();
	private final MutableQuadViewImpl emitter = new MutableQuadViewImpl() {
		{
			data = new int[EncodingFormat.TOTAL_STRIDE];
			clear();
		}

		@Override
		protected void emitDirectly() {
			SectionBufferBuilder builder = bufferBuilderFunc.apply(chunkLayer());
			((SectionBufferBuilderExtension) builder).addQuad(offset.x, offset.y, offset.z, this, quadInstance);
		}
	};

	public TerrainAltModelBlockRendererImpl(boolean ambientOcclusion, boolean cull, BlockColors blockColors, Function<ChunkSectionLayer, SectionBufferBuilder> bufferBuilderFunc) {
		super(ambientOcclusion, cull, blockColors);
		this.bufferBuilderFunc = bufferBuilderFunc;
		quadInstance.setLightCoords(0);
	}

	public void tesselateBlock(float x, float y, float z, BlockAndTintGetter level, BlockPos pos, BlockState blockState, BlockStateModel model, long seed) {
		tesselateBlock(emitter, x, y, z, level, pos, blockState, model, seed);
	}

	@Override
	public boolean transform(MutableQuadView quad) {
		if (cull && shouldCullFace(quad.cullFace())) {
			return false;
		}

		fillQuadInstance((MutableQuadViewImpl) quad, ambientOcclusion && quad.ambientOcclusion().orElse(defaultAo), quad.emissive(), quad.shadeMode() == ShadeMode.VANILLA);
		return true;
	}

	/**
	 * Only fills the instance's brightness and color. Light is applied directly to the quad.
	 */
	private void fillQuadInstance(MutableQuadViewImpl quad, boolean ao, boolean emissive, boolean vanillaShade) {
		if (ao) {
			aoCalc.compute(quad, vanillaShade);

			if (emissive) {
				for (int i = 0; i < 4; i++) {
					quadInstance.setBrightness(i, (short) ARGB.as8BitChannel(aoCalc.ao[i]));
					quad.lightmap(i, LightCoordsUtil.FULL_BRIGHT);
				}
			} else {
				for (int i = 0; i < 4; i++) {
					quadInstance.setBrightness(i, (short) ARGB.as8BitChannel(aoCalc.ao[i]));
					quad.lightmap(i, ExtraLightCoordsUtil.smoothMax(quad.lightmap(i), aoCalc.light[i]));
				}
			}
		} else {
			if (emissive) {
				quad.lightmap(LightCoordsUtil.FULL_BRIGHT, LightCoordsUtil.FULL_BRIGHT, LightCoordsUtil.FULL_BRIGHT, LightCoordsUtil.FULL_BRIGHT);
			} else {
				quad.minLightmap(flatLighter.light(level, blockState, pos, quad));
			}

			flatLighter.computeDirectionalBrightness(level.cardinalLighting(), quad, vanillaShade);

			for (int i = 0; i < 4; i++) {
				quadInstance.setBrightness(i, (short) ARGB.as8BitChannel(flatLighter.brightness[i]));
			}
		}

		int tintIndex = quad.tintIndex();
		quadInstance.setColor(tintIndex == -1 ? -1 : getTintColor(level, blockState, pos, tintIndex));
	}
}
