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

package net.fabricmc.fabric.test.item;

import java.util.function.Function;
import java.util.function.UnaryOperator;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.decoration.painting.PaintingVariant;
import net.minecraft.world.entity.decoration.painting.PaintingVariants;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.gametest.v1.GameTest;

public class CreatorNamespaceTest implements ModInitializer {
	private static final String MOD_ID = "fabric-item-api-v1-testmod";
	public static final Codec<String> NAMESPACE_CODEC = Codec.STRING.validate((string) -> {
		if (Identifier.isValidNamespace(string)) return DataResult.success(string);
		else {
			return DataResult.error(() -> "Non [a-z0-9_.-] character in namespace "+string);
		}
	});
	public static final DataComponentType<String> MOD_NAMESPACE = registerComponent("mod_namespace", (builder) -> builder.persistent(NAMESPACE_CODEC).networkSynchronized(ByteBufCodecs.STRING_UTF8));
	public static final Item NAMESPACE_TEST_ITEM = registerItem("namespace_test", TestItem::new);
	private static final Holder<Potion> TEST_POTION = Registry.registerForHolder(
			BuiltInRegistries.POTION, id("namespace_test"), new Potion("namespace_test"));

	@Override
	public void onInitialize() {
	}

	@GameTest
	public void moddedPainting(GameTestHelper helper) {
		Registry<PaintingVariant> variants = helper.getLevel().registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT);
		Holder<PaintingVariant> variant = variants.getOrThrow(ResourceKey.create(Registries.PAINTING_VARIANT, id("namespace_test")));
		ItemStack painting = new ItemStack(Items.PAINTING);
		painting.set(DataComponents.PAINTING_VARIANT, variant);
		helper.assertValueEqual(painting.getCreatorNamespace(), MOD_ID, "Modded painting");

		ItemStack other = new ItemStack(Items.PAPER);
		other.set(DataComponents.PAINTING_VARIANT, variant);
		helper.assertValueEqual(other.getCreatorNamespace(), "minecraft", "Non-painting with a painting variant");
		helper.succeed();
	}

	@GameTest
	public void vanillaPaintingAndFallbacks(GameTestHelper helper) {
		ItemStack painting = new ItemStack(Items.PAINTING);
		helper.assertValueEqual(painting.getCreatorNamespace(), "minecraft", "Painting without a variant");

		Holder<PaintingVariant> kebab = helper.getLevel().registryAccess().lookupOrThrow(Registries.PAINTING_VARIANT)
				.getOrThrow(PaintingVariants.KEBAB);
		painting.set(DataComponents.PAINTING_VARIANT, kebab);
		helper.assertValueEqual(painting.getCreatorNamespace(), "minecraft", "Vanilla painting");

		painting.set(DataComponents.PAINTING_VARIANT, Holder.direct(kebab.value()));
		helper.assertValueEqual(painting.getCreatorNamespace(), "minecraft", "Painting with an unregistered variant");
		helper.succeed();
	}

	@GameTest
	public void potionArrowAndEnchantedBook(GameTestHelper helper) {
		ItemStack potion = PotionContents.createItemStack(Items.POTION, TEST_POTION);
		ItemStack arrow = PotionContents.createItemStack(Items.TIPPED_ARROW, TEST_POTION);
		ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
		book.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
				.getOrThrow(CustomEnchantmentEffectsTest.WEIRD_IMPALING), 1);

		helper.assertValueEqual(potion.getCreatorNamespace(), MOD_ID, "Potion");
		helper.assertValueEqual(arrow.getCreatorNamespace(), MOD_ID, "Tipped arrow");
		helper.assertValueEqual(book.getCreatorNamespace(), MOD_ID, "Single-enchantment book");
		helper.succeed();
	}

	public static Item registerItem(String id, Function<Item.Properties, Item> factory) {
		ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id(id));

		Item item = factory.apply(new Item.Properties().setId(key));
		return Registry.register(BuiltInRegistries.ITEM, key, item);
	}

	private static <T> DataComponentType<T> registerComponent(String id, UnaryOperator<DataComponentType.Builder<T>> builderOperator) {
		return Registry.register(BuiltInRegistries.DATA_COMPONENT_TYPE, id(id), builderOperator.apply(DataComponentType.builder()).build());
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}

	public static class TestItem extends Item {
		public TestItem(Properties properties) {
			super(properties);
		}

		@Override
		public String getCreatorNamespace(ItemStack stack) {
			return stack.getOrDefault(MOD_NAMESPACE, super.getCreatorNamespace(stack));
		}
	}
}
