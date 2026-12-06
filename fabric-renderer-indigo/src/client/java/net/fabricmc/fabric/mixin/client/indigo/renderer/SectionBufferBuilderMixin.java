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

import java.nio.ByteBuffer;
import java.nio.ByteOrder;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.QuadInstance;
import com.mojang.blaze3d.vertex.SectionBufferBuilder;
import it.unimi.dsi.fastutil.ints.Int2IntMap;
import it.unimi.dsi.fastutil.ints.Int2IntOpenCustomHashMap;
import it.unimi.dsi.fastutil.ints.IntHash;
import org.joml.Vector3fc;
import org.jspecify.annotations.Nullable;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.renderer.chunk.ChunkSectionLayer;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.util.ARGB;

import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadView;
import net.fabricmc.fabric.impl.client.indigo.renderer.render.SectionBufferBuilderExtension;

/// `SectionBufferBuilder` deduplicates baked geometry by using a hash map keyed by `BakedQuad`.
/// To build the buffer, all deduplicated `BakedQuad` instances held in a list are written after the
/// instance face data. Since FRAPI streams baked geometry and does not necessarily create immutable
/// containers for it, deduplicating and writing FRAPI geometry using an analogous design (e.g. a
/// hash map keyed by individual `int[]` or `BakedQuad` instances which hold the quad data) would
/// require churning through massive amounts of temporary objects scattered across the heap.
///
/// Instead, what this mixin does is entirely replace how `SectionBufferBuilder` performs
/// deduplication and writing of baked geometry data. When a quad instance is added to the builder,
/// the baked geometry data is immediately appended to the baked quad buffer. Then, a
/// `Int2IntOpenCustomHashMap` is used to check this new quad against all quads already in the
/// buffer. The map stores indices of quads in the buffer, but performs `hashCode` and `equals`
/// operations on the data referred to by those indices, meaning that looking up the newest baked
/// quad index in the map may return a previous index. If so, the previous index is used and the
/// newly written data is treated as garbage to be overwritten later; otherwise, the baked quad
/// count is incremented and the new index is used.
///
/// To build the buffer, the baked quad buffer is appended in full via a memory copy to the final
/// buffer.
///
/// The main benefit of this approach is that baked geometry data can now be provided in any format,
/// so `QuadView`s can be efficiently appended to the builder. Vanilla `BakedQuad`s are also routed
/// through the new system so that geometry between `QuadView`s and `BakedQuad`s can be
/// deduplicated, and so that deduplication of `BakedQuad`s does not consider fields that are not
/// written to the buffer (as vanilla does).
///
/// Indigo could extend this approach even further: Instead of using a standalone `int[]` as the
/// temporary buffer for terrain geometry data, it could directly use appropriate slices of the
/// baked/instance buffers from this class or at least store data in the correct layout initially.
@Mixin(SectionBufferBuilder.class)
abstract class SectionBufferBuilderMixin implements SectionBufferBuilderExtension {
	@Shadow
	@Final
	private ByteBufferBuilder buffer;
	@Shadow
	private int vertices;
	@Shadow
	@Final
	private ChunkSectionLayer layer;

	@Unique
	@Nullable
	private ByteBuffer bakedQuadData = null;
	@Unique
	@Nullable
	private ByteBuffer bakedQuadDataView1 = null;
	@Unique
	@Nullable
	private ByteBuffer bakedQuadDataView2 = null;
	@Unique
	private final Int2IntMap bakedQuadIndexCache = new Int2IntOpenCustomHashMap(new IntHash.Strategy() {
		@Override
		public int hashCode(int e) {
			long pointer = MemoryUtil.memAddress(bakedQuadData) + (long) (e - 1) * layer.vertexBufferBakedFaceSize();
			long longHashCode = 1;
			int iters = layer.vertexBufferBakedFaceSize() / 32;

			for (int i = 0; i < iters; i++) {
				// Access 32 bytes at once to reduce the number of loop iterations and thus data
				// dependencies between them.
				longHashCode = 31 * 31 * 31 * 31 * longHashCode
						+ 31 * 31 * 31 * MemoryUtil.memGetLong(pointer)
						+ 31 * 31 * MemoryUtil.memGetLong(pointer + 8)
						+ 31 * MemoryUtil.memGetLong(pointer + 16)
						+ MemoryUtil.memGetLong(pointer + 24);
				pointer += 32;
			}

			int hashCode = Long.hashCode(longHashCode);
			iters = (layer.vertexBufferBakedFaceSize() & 32) / 4;

			for (int i = 0; i < iters; i++) {
				hashCode += 31 * hashCode + MemoryUtil.memGetInt(pointer);
				pointer += 4;
			}

			return hashCode;
		}

		@Override
		public boolean equals(int a, int b) {
			// Skip the 0 key; it should never be inserted into the map.
			if (b == 0) {
				return false;
			}

			int vertexBufferBakedFaceSize = layer.vertexBufferBakedFaceSize();
			bakedQuadDataView1.limit(a * vertexBufferBakedFaceSize);
			bakedQuadDataView1.position((a - 1) * vertexBufferBakedFaceSize);
			bakedQuadDataView2.limit(b * vertexBufferBakedFaceSize);
			bakedQuadDataView2.position((b - 1) * vertexBufferBakedFaceSize);
			// ByteBuffer#equals delegates to a vectorized implementation, which is about the
			// fastest we can get. Unfortunately MemoryUtil does not have a memcmp method.
			return bakedQuadDataView1.equals(bakedQuadDataView2);
		}
	});

	{
		bakedQuadIndexCache.defaultReturnValue(-1);
	}

	@Unique
	private int bakedQuadCount = 0;

	@Shadow
	abstract void ensureBuilding();

	@Override
	public void addQuad(float x, float y, float z, QuadView quad, QuadInstance instance) {
		int brightnessPacked = 0;
		long lightCoordsPacked = 0L;

		for (int vertex = 0; vertex < 4; ++vertex) {
			int light = quad.lightmap(vertex);
			long lightPackedRG8 = light & 0xFF | light >>> 8 & 0xFF00;
			long lightCoordShiftVal = 16 * vertex;
			lightCoordsPacked |= (lightPackedRG8 & 0xFFFFL) << (int) lightCoordShiftVal;
			int brightnessShiftVal = 8 * vertex;
			brightnessPacked |= (instance.getBrightness(vertex) & 0xFF) << brightnessShiftVal;
		}

		addQuad(quad, x, y, z, instance.getColor(), brightnessPacked, lightCoordsPacked);
	}

	@Unique
	private void addQuad(QuadView quad, float x, float y, float z, int color, int brightnessPacked, long lightCoordsPacked) {
		ensureBuilding();

		if (vertices >= 16777215) {
			throw new IllegalStateException("Trying to write too many vertices (>16777215) into BufferBuilder");
		} else {
			vertices += 4;
			int bakedQuadIndex = getOrRegisterBakedQuad(quad);
			long pointer = buffer.reserve(layer.vertexBufferFaceSize());
			int positionPacked = SectionBufferBuilder.packPositionChannel(z) << 16 | SectionBufferBuilder.packPositionChannel(y) << 8 | SectionBufferBuilder.packPositionChannel(x);
			MemoryUtil.memPutInt(pointer + 0L, positionPacked);
			int abgr = ARGB.toABGR(color);
			int bgra = abgr << 8 | abgr >>> 24;
			MemoryUtil.memPutInt(pointer + 4L, bgra);
			MemoryUtil.memPutInt(pointer + 8L, brightnessPacked);
			MemoryUtil.memPutLong(pointer + 12L, lightCoordsPacked);
			MemoryUtil.memPutInt(pointer + 20L, bakedQuadIndex);
		}
	}

	@Unique
	private void ensureBakedQuadDataCapacity() {
		if (bakedQuadData == null) {
			bakedQuadData = ByteBuffer.allocateDirect(256 * layer.vertexBufferBakedFaceSize()).order(ByteOrder.nativeOrder());
			bakedQuadDataView1 = bakedQuadData.duplicate();
			bakedQuadDataView2 = bakedQuadData.duplicate();
		} else if (bakedQuadData.capacity() < (bakedQuadCount + 1) * layer.vertexBufferBakedFaceSize()) {
			ByteBuffer newBakedQuadData = ByteBuffer.allocateDirect(2 * bakedQuadData.capacity()).order(ByteOrder.nativeOrder());
			newBakedQuadData.put(bakedQuadData);
			newBakedQuadData.clear();
			bakedQuadData = newBakedQuadData;
			bakedQuadDataView1 = bakedQuadData.duplicate();
			bakedQuadDataView2 = bakedQuadData.duplicate();
		}
	}

	@Unique
	private int nextBakedQuadIndex() {
		// Offset the key by 1 to avoid the 0 key. Int2IntOpenCustomHashMap#find always compares the
		// given key against 0 first, but our equals function is relatively expensive so avoiding
		// the 0 key provides a significant speedup.
		int existingQuadIndex = bakedQuadIndexCache.putIfAbsent(bakedQuadCount + 1, bakedQuadCount);
		return existingQuadIndex != -1 ? existingQuadIndex : bakedQuadCount++;
	}

	@Unique
	private int getOrRegisterBakedQuad(QuadView quad) {
		ensureBakedQuadDataCapacity();

		long pointer = MemoryUtil.memAddress(bakedQuadData) + (long) bakedQuadCount * layer.vertexBufferBakedFaceSize();
		int vertexBufferBakedFaceCornerSize = layer.vertexBufferBakedFaceSize() / 4;

		for (int i = 0; i < 4; ++i) {
			MemoryUtil.memPutFloat(pointer + 0L, quad.x(i));
			MemoryUtil.memPutFloat(pointer + 4L, quad.y(i));
			MemoryUtil.memPutFloat(pointer + 8L, quad.z(i));
			MemoryUtil.memPutFloat(pointer + 12L, quad.u(i));
			MemoryUtil.memPutFloat(pointer + 16L, quad.v(i));
			MemoryUtil.memPutInt(pointer + 20L, ARGB.toABGR(quad.color(i)));
			pointer += vertexBufferBakedFaceCornerSize;
		}

		return nextBakedQuadIndex();
	}

	@Overwrite
	private int getOrRegisterBakedQuad(BakedQuad bakedQuad) {
		ensureBakedQuadDataCapacity();

		long pointer = MemoryUtil.memAddress(bakedQuadData) + (long) bakedQuadCount * layer.vertexBufferBakedFaceSize();
		int vertexBufferBakedFaceCornerSize = layer.vertexBufferBakedFaceSize() / 4;

		for (int i = 0; i < 4; ++i) {
			Vector3fc pos = bakedQuad.position(i);
			MemoryUtil.memPutFloat(pointer + 0L, pos.x());
			MemoryUtil.memPutFloat(pointer + 4L, pos.y());
			MemoryUtil.memPutFloat(pointer + 8L, pos.z());
			MemoryUtil.memPutLong(pointer + 12L, bakedQuad.packedUV(i));
			MemoryUtil.memPutInt(pointer + 20L, -1);
			pointer += vertexBufferBakedFaceCornerSize;
		}

		return nextBakedQuadIndex();
	}

	@Inject(method = "build", at = @At(value = "INVOKE", target = "com/mojang/blaze3d/vertex/SectionBufferBuilder.storeMesh()Lcom/mojang/blaze3d/vertex/MeshData;"))
	private void beforeStoreMesh(CallbackInfoReturnable<@Nullable MeshData> cir) {
		if (bakedQuadCount > 0) {
			int size = bakedQuadCount * layer.vertexBufferBakedFaceSize();
			long pointer = buffer.reserve(size);
			MemoryUtil.memCopy(MemoryUtil.memAddress(bakedQuadData), pointer, size);
		}
	}

	@Inject(method = "addQuad(Lnet/minecraft/client/resources/model/geometry/BakedQuad;FFFIIJ)V", at = @At(value = "INVOKE", target = "net/minecraft/util/ARGB.toABGR(I)I"))
	private void writeColorAlpha(BakedQuad quad, float x, float y, float z, int color, int brightnessPacked, long lightCoordsPacked, CallbackInfo ci, @Local(name = "pointer") long pointer) {
		MemoryUtil.memPutByte(pointer + 4L, (byte) ARGB.alpha(color));
	}
}
