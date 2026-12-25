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

package net.fabricmc.fabric.test.datagen;

import static net.fabricmc.fabric.test.datagen.DataGeneratorTestContent.BLOCK_WITHOUT_ITEM;
import static net.fabricmc.fabric.test.datagen.DataGeneratorTestContent.BLOCK_WITHOUT_LOOT_TABLE;
import static net.fabricmc.fabric.test.datagen.DataGeneratorTestContent.ENTITY_TYPE_WITHOUT_LOOT_TABLE;
import static net.fabricmc.fabric.test.datagen.DataGeneratorTestContent.MOD_ID;
import static net.fabricmc.fabric.test.datagen.DataGeneratorTestContent.SIMPLE_BLOCK;
import static net.fabricmc.fabric.test.datagen.DataGeneratorTestContent.SIMPLE_BLOCK_KEY;
import static net.fabricmc.fabric.test.datagen.DataGeneratorTestContent.SIMPLE_ENTITY_TYPE;
import static net.fabricmc.fabric.test.datagen.DataGeneratorTestContent.SIMPLE_ITEM_GROUP;
import static net.fabricmc.fabric.test.datagen.DataGeneratorTestContent.TEST_DATAGEN_DYNAMIC_REGISTRY_KEY;
import static net.fabricmc.fabric.test.datagen.DataGeneratorTestContent.TEST_DATAGEN_RELOADABLE_REGISTRY_KEY;
import static net.fabricmc.fabric.test.datagen.DataGeneratorTestContent.TEST_DYNAMIC_REGISTRY_EXTRA_ITEM_KEY;
import static net.fabricmc.fabric.test.datagen.DataGeneratorTestContent.TEST_DYNAMIC_REGISTRY_ITEM_KEY;
import static net.fabricmc.fabric.test.datagen.DataGeneratorTestContent.TEST_NUMBER_PROVIDER_KEY;
import static net.fabricmc.fabric.test.datagen.DataGeneratorTestContent.TEST_RELOADABLE_REGISTRY_ITEM_KEY;
import static net.fabricmc.fabric.test.datagen.DataGeneratorTestContent.TEST_SOUND;

import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.advancements.Advancement;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.AdvancementType;
import net.minecraft.advancements.triggers.InventoryChangeTrigger;
import net.minecraft.advancements.triggers.KilledTrigger;
import net.minecraft.advancements.triggers.RecipeUnlockedTrigger;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.HolderSet;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistrySetBuilder;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.MultiRegistryBootstrap;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.registries.codec.RegistryCodecs;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeCategory;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.data.registries.RegistriesDatapackGenerator;
import net.minecraft.data.registries.RegistryPatchGenerator;
import net.minecraft.data.tags.TagsProvider;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.network.chat.Component;
import net.minecraft.references.BlockItemIds;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.BlockItemTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.trading.TradeCost;
import net.minecraft.world.item.trading.TradeSet;
import net.minecraft.world.item.trading.VillagerTrade;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.predicates.LootItemCondition;
import net.minecraft.world.level.storage.loot.predicates.MatchBlock;
import net.minecraft.world.level.storage.loot.providers.number.ints.ConstantValue;
import net.minecraft.world.level.storage.loot.providers.number.ints.ContextIntProviders;

import net.fabricmc.api.EnvType;
import net.fabricmc.fabric.api.datagen.v1.DataGeneratorEntrypoint;
import net.fabricmc.fabric.api.datagen.v1.FabricDataGenerator;
import net.fabricmc.fabric.api.datagen.v1.FabricPackOutput;
import net.fabricmc.fabric.api.datagen.v1.JsonKeySortOrderCallback;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricAdvancementProvider;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricBlockLootSubProvider;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricBrewingProvider;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricCodecDataProvider;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricDynamicRegistryProvider;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricEntityLootSubProvider;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricLanguageProvider;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricRecipeProvider;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricTagsProvider;
import net.fabricmc.fabric.api.datagen.v1.provider.SimpleFabricLootTableSubProvider;
import net.fabricmc.fabric.api.recipe.v1.ingredient.DefaultCustomIngredients;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceCondition;
import net.fabricmc.fabric.api.resource.conditions.v1.ResourceConditions;
import net.fabricmc.loader.api.FabricLoader;

public class DataGeneratorTestEntrypoint implements DataGeneratorEntrypoint {
	private static final ResourceCondition ALWAYS_LOADED = ResourceConditions.alwaysTrue();
	private static final ResourceCondition NEVER_LOADED = ResourceConditions.alwaysFalse();

	private static final ResourceKey<Recipe<?>> POTATO_DUPLICATION_RECIPE = ResourceKey.create(Registries.RECIPE, Identifier.fromNamespaceAndPath("fabric-data-gen-api-v1-testmod", "test/potato_duplication"));

	@Override
	public void addJsonKeySortOrders(JsonKeySortOrderCallback callback) {
		callback.add("trigger", 0);
	}

	@Override
	public void onInitializeDataGenerator(FabricDataGenerator dataGenerator) {
		final FabricDataGenerator.Pack pack = dataGenerator.createPack();

		addRegistryEntries(pack, dataGenerator.getWorldRegistries(), dataGenerator.getRegistries());

		pack.addProvider(TestRecipeProvider::new);
		pack.addProvider(TestAdvancementProvider::new);
		pack.addProvider(TestBlockLootSubProvider::new);
		pack.addProvider(TestEntityLootSubProvider::new);
		pack.addProvider(TestBarterLootTableSubProvider::new);
		pack.addProvider(ExistingEnglishLangProvider::new);
		pack.addProvider(JapaneseLangProvider::new);
		pack.addProvider(TestDynamicRegistryProvider::new);
		pack.addProvider(TestReloadableDynamicRegistryProvider::new);
		pack.addProvider(TestPredicateProvider::new);
		pack.addProvider(TestCustomCodecProvider::new);

		TestBlockTagsProvider blockTagsProvider = pack.addProvider(TestBlockTagsProvider::new);
		pack.addProvider((output, registries) -> new TestItemTagsProvider(output, registries, blockTagsProvider));
		pack.addProvider(TestBiomeTagsProvider::new);
		pack.addProvider(TestGameEventTagsProvider::new);
		pack.addProvider(TestVanillaSoundEventTagsProvider::new);

		if (System.getProperty("fabric-data-generation-api-v1.test-failure") != null) {
			pack.addProvider(TestThrowingDynamicRegistryProvider::new);
		}

		// TODO replace with a client only entrypoint with FMJ 2
		if (FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT) {
			try {
				Class<?> clientEntrypointClass = Class.forName("net.fabricmc.fabric.test.datagen.client.DataGeneratorClientTestEntrypoint");
				DataGeneratorEntrypoint entrypoint = (DataGeneratorEntrypoint) clientEntrypointClass.getConstructor().newInstance();
				entrypoint.onInitializeDataGenerator(dataGenerator);
			} catch (ClassNotFoundException | NoSuchMethodException | InstantiationException | IllegalAccessException | InvocationTargetException e) {
				throw new RuntimeException(e);
			}
		}

		FabricDataGenerator.Pack extraPack = dataGenerator.createBuiltinResourcePack(Identifier.fromNamespaceAndPath(MOD_ID, "extra"));
		CompletableFuture<HolderLookup.Provider> extraRegistriesFuture = RegistryPatchGenerator.createWorldLookup(dataGenerator.getWorldRegistries(), new RegistrySetBuilder()
				.add(TEST_DATAGEN_DYNAMIC_REGISTRY_KEY, c ->
						c.register(TEST_DYNAMIC_REGISTRY_EXTRA_ITEM_KEY, new DataGeneratorTestContent.TestDatagenObject(":tiny_potato:"))
				)
		).thenApply(RegistrySetBuilder.PatchedRegistries::full);
		extraPack.addProvider((FabricPackOutput out) -> new TestExtraDynamicRegistryProvider(out, extraRegistriesFuture));
	}

	@Override
	public void buildRegistry(RegistrySetBuilder registryBuilder) {
		registryBuilder.add(
				TEST_DATAGEN_DYNAMIC_REGISTRY_KEY,
				this::bootstrapTestDatagenRegistry
		);
		// do NOT add TEST_DATAGEN_DYNAMIC_EMPTY_REGISTRY_KEY, should still work without it
	}

	@Override
	public void buildReloadableRegistry(RegistrySetBuilder registryBuilder) {
		registryBuilder.add(new MultiRegistryBootstrap() {
			@Override
			public Set<ResourceKey<? extends Registry<?>>> requestedRegistries() {
				return Set.of(Registries.ADVANCEMENT, Registries.RECIPE);
			}

			@Override
			public void run(BootstrapGetter registries) {
				createReloadableRecipeProvider(registries.get(Registries.RECIPE), registries.get(Registries.ADVANCEMENT)).buildRecipes();
			}
		});
	}

	private void bootstrapTestDatagenRegistry(BootstrapContext<DataGeneratorTestContent.TestDatagenObject> context) {
		context.register(TEST_DYNAMIC_REGISTRY_ITEM_KEY, new DataGeneratorTestContent.TestDatagenObject(":tiny_potato:"));
	}

	private void addRegistryEntries(
			FabricDataGenerator.Pack pack, CompletableFuture<HolderLookup.Provider> worldRegistries, CompletableFuture<HolderLookup.Provider> reloadableRegistries
	) {
		CompletableFuture<RegistrySetBuilder.PatchedRegistries> extraReloadableRegistries = RegistryPatchGenerator.createReloadableLookup(
				worldRegistries, reloadableRegistries,
				new RegistrySetBuilder()
						.add(TEST_DATAGEN_RELOADABLE_REGISTRY_KEY, b -> {
							b.register(TEST_RELOADABLE_REGISTRY_ITEM_KEY, new DataGeneratorTestContent.TestDatagenObject("test"));
						})
		);

		pack.addProvider((PackOutput o) -> RegistriesDatapackGenerator.forReloadableLayer(o, extraReloadableRegistries.thenApply(RegistrySetBuilder.PatchedRegistries::patches)));
	}

	private static class TestRecipeProvider extends FabricRecipeProvider {
		private TestRecipeProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registryLookupFuture) {
			super(output, registryLookupFuture);
		}

		@Override
		protected RecipeProvider createRecipeProvider(HolderLookup.Provider registries, BootstrapContext<Recipe<?>> recipes, BootstrapContext<Advancement> advancements) {
			return new RecipeProvider(recipes, advancements) {
				@Override
				public void buildRecipes() {
					new FabricBrewingProvider(output) {
						@Override
						protected void buildMixes() {
							buildMix(Potions.WATER, SIMPLE_BLOCK.asItem(), DataGeneratorTestContent.HASTE_POTION);
							buildMix(Potions.AWKWARD, SIMPLE_BLOCK.asItem(), DataGeneratorTestContent.HASTE_POTION);
							buildMix(Potions.POISON, SIMPLE_BLOCK.asItem(), DataGeneratorTestContent.HASTE_POTION);
							buildMix(DataGeneratorTestContent.EXAMPLE_POTION, SIMPLE_BLOCK.asItem(), DataGeneratorTestContent.HASTE_POTION);
							buildMix(DataGeneratorTestContent.HASTE_POTION, Items.DIAMOND, Potions.POISON);
						}
					}.buildRecipes();

					planksFromLog(SIMPLE_BLOCK, ItemTags.ACACIA_LOGS, 1);

					shapeless(RecipeCategory.MISC, Items.DIAMOND_ORE, 4).requires(Items.ITEM_FRAME)
							.unlockedBy("has_frame", has(Items.ITEM_FRAME))
							.save(withConditions(this.output, ResourceConditions.registryContains(Registries.ITEM, BuiltInRegistries.ITEM.getKey(Items.DIAMOND_BLOCK))));
					shapeless(RecipeCategory.MISC, Items.EMERALD, 4).requires(Items.ITEM_FRAME, 2)
							.unlockedBy("has_frame", has(Items.ITEM_FRAME))
							.save(withConditions(this.output, ResourceConditions.registryContains(Biomes.PLAINS, Biomes.BADLANDS)));

					shapeless(RecipeCategory.MISC, Items.GOLD_INGOT).requires(Items.DIRT).unlockedBy("has_dirt", has(Items.DIRT)).save(withConditions(this.output, NEVER_LOADED));
					shapeless(RecipeCategory.MISC, Items.DIAMOND).requires(Items.STICK).unlockedBy("has_stick", has(Items.STICK)).save(withConditions(this.output, ALWAYS_LOADED));

					/* Generate test recipes using all types of custom ingredients for easy testing */
					// Testing procedure for vanilla and fabric clients:
					// - Create a new fabric server with the ingredient API.
					// - Copy the generated recipes to a datapack, for example to world/datapacks/<packname>/data/test/recipe/.
					// - Remember to also include a pack.mcmeta file in world/datapacks/<packname>.
					// (see https://minecraft.wiki/w/Tutorials/Creating_a_data_pack)
					// - Start the server and connect to it with a vanilla client.
					// - Test all the following recipes

					// Test partial NBT
					// 1 undamaged pickaxe + 8 pickaxes with any damage value to test shapeless matching logic.
					// Interesting test cases:
					// - 9 damaged pickaxes should not match.
					// - 9 undamaged pickaxes should match.
					// - 1 undamaged pickaxe + 8 damaged pickaxes should match (regardless of the position).
					// - 1 undamaged renamed pickaxe + 8 damaged pickaxes should match (components are not strictly matched here).
					shapeless(RecipeCategory.MISC, Items.DIAMOND_BLOCK)
							.requires(Ingredient.of(Items.DIAMOND_PICKAXE))
							.requires(Ingredient.of(Items.DIAMOND_PICKAXE))
							.requires(Ingredient.of(Items.DIAMOND_PICKAXE))
							.requires(Ingredient.of(Items.DIAMOND_PICKAXE))
							.requires(DefaultCustomIngredients.components(
								Ingredient.of(Items.DIAMOND_PICKAXE),
								DataComponentPatch.builder()
									.set(DataComponents.DAMAGE, 0)
									.build()
								)
							)
							.requires(Ingredient.of(Items.DIAMOND_PICKAXE))
							.requires(Ingredient.of(Items.DIAMOND_PICKAXE))
							.requires(Ingredient.of(Items.DIAMOND_PICKAXE))
							.requires(Ingredient.of(Items.DIAMOND_PICKAXE))
							.unlockedBy("has_pickaxe", has(Items.DIAMOND_PICKAXE))
							.save(this.output);

					// Test AND
					// To test: charcoal should give a torch, but coal should not.
					shapeless(RecipeCategory.MISC, Items.TORCH)
							// charcoal only
							.requires(DefaultCustomIngredients.all(tag(ItemTags.COALS), Ingredient.of(Items.CHARCOAL)))
							.unlockedBy("has_charcoal", has(Items.CHARCOAL))
							.save(this.output);

					// Test OR
					// To test: a golden pickaxe or a golden shovel should give a block of gold.
					shapeless(RecipeCategory.MISC, Items.GOLD_BLOCK)
							.requires(DefaultCustomIngredients.any(Ingredient.of(Items.GOLDEN_PICKAXE), Ingredient.of(Items.GOLDEN_SHOVEL)))
							.unlockedBy("has_pickaxe", has(Items.GOLDEN_PICKAXE))
							.unlockedBy("has_shovel", has(Items.GOLDEN_SHOVEL))
							.save(this.output);

					// Test difference
					// To test: only copper, netherite and emerald should match the recipe.
					shapeless(RecipeCategory.MISC, Items.BEACON)
							.requires(DefaultCustomIngredients.difference(
									DefaultCustomIngredients.any(
											tag(ItemTags.BEACON_PAYMENT_ITEMS),
											Ingredient.of(Items.COPPER_INGOT)),
									Ingredient.of(Items.IRON_INGOT, Items.GOLD_INGOT, Items.DIAMOND)))
							.unlockedBy("has_payment", has(ItemTags.BEACON_PAYMENT_ITEMS))
							.save(this.output);

					// Test stonecutting
					stonecutterResultFromBase(RecipeCategory.BUILDING_BLOCKS, SIMPLE_BLOCK, Items.GLASS);
				}
			};
		}

		@Override
		public String getName() {
			return "Test Recipes";
		}
	}

	private static RecipeProvider createReloadableRecipeProvider(BootstrapContext<Recipe<?>> recipes, BootstrapContext<Advancement> advancements) {
		return new RecipeProvider(recipes, advancements) {
			@Override
			public void buildRecipes() {
				shapeless(RecipeCategory.TOOLS, Items.POTATO, 4)
						.requires(Items.DIRT)
						.requires(Items.POTATO)
						.unlockedBy("potato", InventoryChangeTrigger.TriggerInstance.hasItems(Items.POTATO))
						.save(output, POTATO_DUPLICATION_RECIPE);
			}
		};
	}

	private static class ExistingEnglishLangProvider extends FabricLanguageProvider {
		private ExistingEnglishLangProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registriesLookupFuture) {
			super(output, registriesLookupFuture);
		}

		@Override
		public void generateTranslations(HolderLookup.Provider registryLookup, TranslationBuilder translationBuilder) {
			translationBuilder.add(SIMPLE_BLOCK, "Simple Block");
			translationBuilder.add(Identifier.fromNamespaceAndPath(MOD_ID, "identifier_test"), "Identifier Test");
			translationBuilder.add(EntityTypes.ALLAY, "Allay");
			translationBuilder.add(Attributes.ARMOR, "Generic Armor");
			translationBuilder.add(TEST_SOUND, "Test Sound");

			try {
				Optional<Path> path = packOutput.getModContainer().findPath("assets/testmod/lang/en_us.base.json");

				if (path.isPresent()) {
					translationBuilder.add(path.get());
				} else {
					throw new RuntimeException("The existing language file could not be found in the testmod assets!");
				}
			} catch (IOException e) {
				throw new RuntimeException(e);
			}

			try {
				translationBuilder.add(EntityTypes.ALLAY, "Allay Duplicate Test");
			} catch (RuntimeException e) {
				LOGGER.info("Duplicate test passed.");
			}
		}
	}

	private static class JapaneseLangProvider extends FabricLanguageProvider {
		private JapaneseLangProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registriesFuture) {
			super(output, "ja_jp", registriesFuture);
		}

		@Override
		public void generateTranslations(HolderLookup.Provider registryLookup, TranslationBuilder translationBuilder) {
			translationBuilder.add(SIMPLE_BLOCK, "シンプルブロック");
			translationBuilder.add(SIMPLE_ITEM_GROUP, "データ生成項目");
			translationBuilder.add("this.is.a.test", "こんにちは");
		}
	}

	private static class TestBlockTagsProvider extends FabricTagsProvider.BlockTagsProvider {
		TestBlockTagsProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registriesFuture) {
			super(output, registriesFuture);
		}

		@Override
		protected void addTags(HolderLookup.Provider registries) {
			builder(BlockTags.FIRE).add(SIMPLE_BLOCK_KEY.block()).setReplace(true);
			builder(BlockTags.DIRT).add(SIMPLE_BLOCK_KEY.block());
			builder(BlockItemTags.ACACIA_LOGS.block()).forceAddTag(BlockTags.ANIMALS_SPAWNABLE_ON);

			aliasGroup("flowers")
					.add(BlockTags.FLOWERS, BlockTags.FLOWER_POTS);
			aliasGroup(Identifier.fromNamespaceAndPath("other_namespace", "flowers"))
					.add(BlockTags.FLOWERS, BlockTags.FLOWER_POTS);

			builder(BlockTags.SUPPORTS_WARPED_FUNGUS)
					.remove(BlockItemIds.SOUL_SOIL.block())
					.removeTag(BlockTags.DIRT);

			builder(BlockTags.NEEDS_DIAMOND_TOOL)
					.remove(
							BlockItemIds.ANCIENT_DEBRIS.block(),
							BlockItemIds.NETHERITE_BLOCK.block(),
							BlockItemIds.OBSIDIAN.block()
					);
			builder(BlockTags.CLIMBABLE)
					.add(BlockItemIds.GLAZED_TERRACOTTA.blue().block())
					.add(BlockItemIds.GLAZED_TERRACOTTA.brown().block())
					.remove(BlockItemIds.GLAZED_TERRACOTTA.blue().block());
		}
	}

	private static class TestItemTagsProvider extends FabricTagsProvider.ItemTagsProvider {
		private TestItemTagsProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registriesFuture, BlockTagsProvider blockTagsProvider) {
			super(output, registriesFuture, blockTagsProvider);
		}

		@Override
		protected void addTags(HolderLookup.Provider registries) {
			copy(BlockTags.DIRT, ItemTags.DIRT);
		}
	}

	private static class TestBiomeTagsProvider extends FabricTagsProvider<Biome> {
		private TestBiomeTagsProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registriesFuture) {
			super(output, Registries.BIOME, registriesFuture);
		}

		@Override
		protected void addTags(HolderLookup.Provider registries) {
			builder(TagKey.create(Registries.BIOME, Identifier.fromNamespaceAndPath(MOD_ID, "biome_tag_test")))
					.add(Biomes.BADLANDS)
					.add(Biomes.BAMBOO_JUNGLE)
					.add(Biomes.BASALT_DELTAS);
		}
	}

	private static class TestGameEventTagsProvider extends FabricTagsProvider<GameEvent> {
		private TestGameEventTagsProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registriesFuture) {
			super(output, Registries.GAME_EVENT, registriesFuture);
		}

		@Override
		protected void addTags(HolderLookup.Provider registries) {
			builder(TagKey.create(Registries.GAME_EVENT, Identifier.fromNamespaceAndPath(MOD_ID, "game_event_tag_test")))
					.add(GameEvent.SHRIEK.key());
		}
	}

	private static class TestAdvancementProvider extends FabricAdvancementProvider {
		private TestAdvancementProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registryLookup) {
			super(output, registryLookup);
		}

		@Override
		public void generateAdvancement(HolderLookup.Provider registryLookup, Consumer<AdvancementHolder> consumer) {
			AdvancementHolder root = Advancement.Builder.advancement()
					.rootDisplay(
							SIMPLE_BLOCK.asItem(),
							Component.translatable("advancements.test.root.title"),
							Component.translatable("advancements.test.root.description"),
							Identifier.withDefaultNamespace("textures/gui/advancements/backgrounds/end.png"),
							AdvancementType.TASK,
							false, false, false)
					.addCriterion("killed_something", KilledTrigger.TriggerInstance.playerKilledEntity())
					.save(consumer, Identifier.fromNamespaceAndPath(MOD_ID, "test/root"));
			AdvancementHolder rootNotLoaded = Advancement.Builder.advancement()
					.rootDisplay(
							SIMPLE_BLOCK.asItem(),
							Component.translatable("advancements.test.root_not_loaded.title"),
							Component.translatable("advancements.test.root_not_loaded.description"),
							Identifier.withDefaultNamespace("textures/gui/advancements/backgrounds/end.png"),
							AdvancementType.TASK,
							false, false, false)
					.addCriterion("killed_something", KilledTrigger.TriggerInstance.playerKilledEntity())
					.save(withConditions(consumer, NEVER_LOADED), Identifier.fromNamespaceAndPath(MOD_ID, "test/root_not_loaded"));

			AdvancementHolder adventureChild = Advancement.Builder.advancement()
					.display(SIMPLE_BLOCK.asItem(),
							Component.translatable("advancements.test.adventure_child.title"),
							Component.translatable("advancements.test.adventure_child.description"),
							AdvancementType.GOAL,
							false, false, false
					)
					.addCriterion("killed_something", KilledTrigger.TriggerInstance.playerKilledEntity())
					.parent(createPlaceholder(Identifier.withDefaultNamespace("adventure/root")))
					.save(consumer, Identifier.fromNamespaceAndPath(MOD_ID, "test/adventure_child"));

			AdvancementHolder recipeDependent = Advancement.Builder.advancement()
					.display(Items.POTATO,
							Component.literal("Potato Duplication Recipe Dependent"),
							Component.literal("You unlocked the Potato Duplication recipe."),
							AdvancementType.GOAL,
							false, false, false
					)
					.addCriterion("recipe_unlocked", RecipeUnlockedTrigger.unlocked(registryLookup.getOrThrow(POTATO_DUPLICATION_RECIPE)))
					.parent(root)
					.save(consumer, Identifier.fromNamespaceAndPath(MOD_ID, "test/recipe_depentent"));
		}
	}

	private static class TestBlockLootSubProvider extends FabricBlockLootSubProvider {
		private TestBlockLootSubProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registryLookup) {
			super(output, registryLookup);
		}

		@Override
		public void generate() {
			// Same condition twice to test recursive condition adding
			withConditions(ALWAYS_LOADED).withConditions(ResourceConditions.not(NEVER_LOADED)).dropWhenSilkTouch(SIMPLE_BLOCK);
			add(BLOCK_WITHOUT_ITEM, createSingleItemTable(SIMPLE_BLOCK)
					.setRandomSequence(Identifier.fromNamespaceAndPath(MOD_ID, "custom_sequence")));

			excludeFromStrictValidation(BLOCK_WITHOUT_LOOT_TABLE);
		}
	}

	public static class TestEntityLootSubProvider extends FabricEntityLootSubProvider {
		private TestEntityLootSubProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registryLookup) {
			super(output, registryLookup);
		}

		@Override
		public void generate() {
			this.withConditions(ALWAYS_LOADED)
					.withConditions(ResourceConditions.not(NEVER_LOADED))
					.add(
							SIMPLE_ENTITY_TYPE,
							LootTable.lootTable().withPool(LootPool.lootPool().add(LootItem.lootTableItem(SIMPLE_BLOCK.asItem())))
					);

			this.excludeFromStrictValidation(ENTITY_TYPE_WITHOUT_LOOT_TABLE);
		}
	}

	private static class TestBarterLootTableSubProvider extends SimpleFabricLootTableSubProvider {
		private TestBarterLootTableSubProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registryLookup) {
			super(output, registryLookup, LootContextParamSets.PIGLIN_BARTER);
		}

		@Override
		public void generate(BiConsumer<ResourceKey<LootTable>, LootTable.Builder> consumer) {
			withConditions(consumer, ALWAYS_LOADED).accept(
					BuiltInLootTables.PIGLIN_BARTERING,
					LootTable.lootTable().withPool(
							LootPool.lootPool().setRolls(ContextIntProviders.exactly(1)).add(LootItem.lootTableItem(SIMPLE_BLOCK))
					)
			);
		}
	}

	/**
	 * Tests generating files for a custom dynamic registry.
	 * Note that Biome API testmod provides the test for vanilla dynamic registries.
	 */
	private static class TestDynamicRegistryProvider extends FabricDynamicRegistryProvider {
		TestDynamicRegistryProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registriesFuture) {
			super(output, registriesFuture);
		}

		@Override
		protected void configure(HolderLookup.Provider registries, Entries entries) {
			entries.add(
					registries.lookupOrThrow(TEST_DATAGEN_DYNAMIC_REGISTRY_KEY), TEST_DYNAMIC_REGISTRY_ITEM_KEY,
					ResourceConditions.allModsLoaded(MOD_ID)
			);
		}

		@Override
		public String getName() {
			return "Test Dynamic Registry";
		}
	}

	/**
	 * Tests generating files for a reloadable dynamic registry.
	 */
	private static class TestReloadableDynamicRegistryProvider extends FabricDynamicRegistryProvider {
		private TestReloadableDynamicRegistryProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registriesFuture) {
			super(output, registriesFuture);
		}

		@Override
		protected void configure(HolderLookup.Provider registries, Entries entries) {
			registries.lookupOrThrow(Registries.LOOT_TABLE)
					.getOrThrow(BuiltInLootTables.PIGLIN_BARTERING);

			Advancement vanillaAdvancement = registries.lookupOrThrow(Registries.ADVANCEMENT).getOrThrow(ResourceKey.create(Registries.ADVANCEMENT, Identifier.withDefaultNamespace("recipes/misc/stick"))).value();
			Advancement.CODEC.encodeStart(registries.createSerializationContext(JsonOps.INSTANCE), vanillaAdvancement).getOrThrow();

			entries.add(
					TEST_NUMBER_PROVIDER_KEY,
					new ConstantValue(123)
			);

			entries.add(registries.getOrThrow(POTATO_DUPLICATION_RECIPE));
		}

		@Override
		public String getName() {
			return "Test Reloadable Dynamic Registry";
		}
	}

	/**
	 * Test generating files for a patched/extended dynamic registry.
	 */
	private static class TestExtraDynamicRegistryProvider extends FabricDynamicRegistryProvider {
		TestExtraDynamicRegistryProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registriesFuture) {
			super(output, registriesFuture);
		}

		@Override
		protected void configure(HolderLookup.Provider registries, Entries entries) {
			entries.add(registries.lookupOrThrow(TEST_DATAGEN_DYNAMIC_REGISTRY_KEY), TEST_DYNAMIC_REGISTRY_EXTRA_ITEM_KEY);
		}

		@Override
		public String getName() {
			return "Test Dynamic Registry";
		}
	}

	private static class TestPredicateProvider extends FabricCodecDataProvider<LootItemCondition> {
		private TestPredicateProvider(FabricPackOutput packOutput, CompletableFuture<HolderLookup.Provider> registriesFuture) {
			super(packOutput, registriesFuture, Registries.PREDICATE, LootItemCondition.DIRECT_CODEC);
		}

		@Override
		protected void configure(BiConsumer<Identifier, LootItemCondition> provider, HolderLookup.Provider registryLookup) {
			provider.accept(Identifier.fromNamespaceAndPath(MOD_ID, "predicate_test"), MatchBlock.blockMatches(
					registryLookup.lookupOrThrow(Registries.BLOCK), Blocks.MELON).build()); // Pretend this actually does something and we cannot access the blocks directly
		}

		@Override
		public String getName() {
			return "Predicates";
		}
	}

	private static class TestCustomCodecProvider extends FabricCodecDataProvider<TestCustomCodecProvider.Entry> {
		private TestCustomCodecProvider(FabricPackOutput packOutput, CompletableFuture<HolderLookup.Provider> registriesFuture) {
			super(packOutput, registriesFuture, PackOutput.Target.DATA_PACK, "biome_entry", Entry.CODEC);
		}

		@Override
		protected void configure(BiConsumer<Identifier, Entry> provider, HolderLookup.Provider registryLookup) {
			HolderGetter<Biome> biomes = registryLookup.lookupOrThrow(Registries.BIOME);
			provider.accept(Identifier.fromNamespaceAndPath(MOD_ID, "custom_codec_test"), new Entry(biomes.getOrThrow(Biomes.PLAINS)));
		}

		@Override
		public String getName() {
			return "Codec Test Using Dynamic Registry";
		}

		private record Entry(Holder<Biome> biome) {
			private static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
					RegistryCodecs.holder(Registries.BIOME).fieldOf("biome").forGetter(Entry::biome)
			).apply(instance, Entry::new));
		}
	}

	/**
	 * Ensure that vanilla generators that do not extend {@linkplain FabricTagsProvider} still work.
	 * @see <a href="https://github.com/FabricMC/fabric-api/issues/5431">github-5431</a>
	 */
	private static class TestVanillaSoundEventTagsProvider extends TagsProvider<SoundEvent> {
		private TestVanillaSoundEventTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider) {
			super(output, Registries.SOUND_EVENT, lookupProvider);
		}

		private static ResourceKey<SoundEvent> key(Holder<SoundEvent> holder) {
			return holder.unwrapKey().orElseThrow();
		}

		@Override
		protected void addTags(HolderLookup.Provider registries) {
			tag(DataGeneratorTestContent.EQUIP_SOUNDS)
					.add(key(SoundEvents.ARMOR_EQUIP_TURTLE))
					.add(key(SoundEvents.ARMOR_EQUIP_ELYTRA))
					.add(key(SoundEvents.ARMOR_EQUIP_LEATHER))
					.add(key(SoundEvents.ARMOR_EQUIP_CHAIN))
					.add(key(SoundEvents.ARMOR_EQUIP_COPPER))
					.add(key(SoundEvents.ARMOR_EQUIP_IRON))
					.add(key(SoundEvents.ARMOR_EQUIP_GOLD))
					.add(key(SoundEvents.ARMOR_EQUIP_DIAMOND))
					.add(key(SoundEvents.ARMOR_EQUIP_NETHERITE))
					.add(key(SoundEvents.ARMOR_EQUIP_GENERIC));
		}
	}

	private static class TestThrowingDynamicRegistryProvider extends FabricDynamicRegistryProvider {
		private TestThrowingDynamicRegistryProvider(FabricPackOutput output, CompletableFuture<HolderLookup.Provider> registriesFuture) {
			super(output, registriesFuture);
		}

		@Override
		protected void configure(HolderLookup.Provider registries, Entries entries) {
			// TradeSet doesn't allow HolderSets with direct holder entries, causing it to fail serializing this object.
			entries.add(ResourceKey.create(Registries.TRADE_SET, Identifier.fromNamespaceAndPath("fabric-data-gen-api-v1-testmod", "throw")),
					new TradeSet(HolderSet.direct(Holder.direct(
							VillagerTrade.builder(new TradeCost(Items.STONE, 1), new ItemStackTemplate(Items.STONE), 1, 1, 1).build()
					)), ContextIntProviders.exactly(1), false, Optional.empty()));
		}

		@Override
		public String getName() {
			return "Test Throwing Dynamic Registry";
		}
	}
}
