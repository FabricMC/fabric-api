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

package net.fabricmc.fabric.test.resource.conditions;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;
import org.junit.jupiter.api.io.TempDir;

import net.minecraft.SharedConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;

import net.fabricmc.fabric.api.resource.conditions.v1.FabricOverlayMetadataSection;
import net.fabricmc.fabric.impl.resource.conditions.ResourceConditionsImpl;

public class FabricOverlayMetadataSectionTest {
	@BeforeAll
	static void setup() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		new ResourceConditionsImpl().onInitialize();
	}

	private static DataResult<FabricOverlayMetadataSection> decode(String directory) {
		JsonObject section = JsonParser.parseString("""
				{"entries": [{"condition": {"condition": "fabric:true"}}]}
				""").getAsJsonObject();
		section.getAsJsonArray("entries").get(0).getAsJsonObject().addProperty("directory", directory);
		return FabricOverlayMetadataSection.TYPE.codec().parse(JsonOps.INSTANCE, section);
	}

	@TestFactory
	Stream<DynamicTest> validDirectories() {
		return Stream.of("main/folder1", "a/b/c", "folder.v2/x", "Overlay_A-1.2", ".hidden")
				.map(path -> dynamicTest(path, () -> assertEquals(path, decode(path).getOrThrow().overlays().getFirst().overlay())));
	}

	@TestFactory
	Stream<DynamicTest> invalidDirectories() {
		return Stream.of("/main", "main/", "main//folder", "../main", "main/../x", "./main", "main/./x",
				"main\\folder", "with space", "", ".", "..", "main/.", "main/..", "C:/main")
				.map(path -> dynamicTest("Reject '" + path + "'", () -> {
					String message = decode(path).error().orElseThrow(() -> new AssertionError("Accepted '" + path + "'")).message();
					assertTrue(message.contains("Directory name is invalid"), message);
				}));
	}

	@Test
	void directoryPack(@TempDir Path root) throws IOException {
		writePack(root);
		checkOverlays(new PathPackResources.PathResourcesSupplier(root));
	}

	@Test
	void zipPack(@TempDir Path root) throws IOException {
		Path zip = root.resolve("pack.zip");

		try (FileSystem fs = FileSystems.newFileSystem(zip, Map.of("create", "true"))) {
			writePack(fs.getPath("/"));
		}

		checkOverlays(new FilePackResources.FileResourcesSupplier(zip));
	}

	private static void writePack(Path root) throws IOException {
		Files.writeString(root.resolve("pack.mcmeta"), """
				{
					"pack": {"description": "Overlay test", "min_format": 71, "max_format": 2048},
					"fabric:overlays": {"entries": [
						{"directory": "main/folder1", "condition": {"condition": "fabric:true"}},
						{"directory": "main/folder2", "condition": {"condition": "fabric:false"}}
					]}
				}""");
		Files.writeString(Files.createDirectories(root.resolve("main/folder1/assets/test/files")).resolve("enabled.txt"), "enabled");
		Files.writeString(Files.createDirectories(root.resolve("main/folder2/assets/test/files")).resolve("disabled.txt"), "disabled");
	}

	private static void checkOverlays(Pack.ResourcesSupplier supplier) throws IOException {
		PackLocationInfo info = new PackLocationInfo("test", Component.literal("Test"), PackSource.DEFAULT, Optional.empty());
		Pack pack = Pack.readMetaAndCreate(info, supplier, PackType.CLIENT_RESOURCES, new PackSelectionConfig(false, Pack.Position.TOP, false));
		assertNotNull(pack);

		try (PackResources resources = pack.open().findFirst().orElseThrow()) {
			Identifier enabled = Identifier.fromNamespaceAndPath("test", "files/enabled.txt");
			assertTrue(resources.getNamespaces(PackType.CLIENT_RESOURCES).contains("test"));
			Set<Identifier> listed = new HashSet<>();
			resources.listResources(PackType.CLIENT_RESOURCES, "test", "files", (id, file) -> listed.add(id));
			assertEquals(Set.of(enabled), listed);
			assertNull(resources.getResource(PackType.CLIENT_RESOURCES, Identifier.fromNamespaceAndPath("test", "files/disabled.txt")));
			IoSupplier<InputStream> resource = resources.getResource(PackType.CLIENT_RESOURCES, enabled);
			assertNotNull(resource);

			try (InputStream input = resource.get()) {
				assertEquals("enabled", new String(input.readAllBytes(), StandardCharsets.UTF_8));
			}
		}
	}
}
