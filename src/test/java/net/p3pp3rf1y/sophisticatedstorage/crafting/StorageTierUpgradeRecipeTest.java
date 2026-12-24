package net.p3pp3rf1y.sophisticatedstorage.crafting;

import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.*;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedstorage.item.ChestBlockItem;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class StorageTierUpgradeRecipeTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		ModBlocks.DIAMOND_CHEST_ITEM.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModBlocks.NETHERITE_CHEST_ITEM.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModBlocks.DIAMOND_TANK_ITEM.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModBlocks.NETHERITE_TANK_ITEM.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
	}

	@Test
	void singleStorageRecipesOnlyMatchUnlinkedOrPrimaryStorage() {
		ItemStack storage = new ItemStack(ModBlocks.DIAMOND_CHEST_ITEM.get());
		assertUpgradeEligibility(storage, new StorageTierUpgradeRecipe(shaped(storage)), new StorageTierUpgradeShapelessRecipe(shapeless(storage)));
	}

	@Test
	void doubleChestRecipesOnlyMatchUnlinkedOrPrimaryStorage() {
		ItemStack storage = new ItemStack(ModBlocks.DIAMOND_CHEST_ITEM.get());
		ChestBlockItem.setDoubleChest(storage, true);
		assertUpgradeEligibility(storage, new DoubleChestTierUpgradeRecipe(shaped(storage)), new DoubleChestTierUpgradeShapelessRecipe(shapeless(storage)));
	}

	@Test
	void tankRecipesOnlyMatchUnlinkedOrPrimaryStorageAndCannotAssembleASecondary() {
		ItemStack storage = new ItemStack(ModBlocks.DIAMOND_TANK_ITEM.get());
		ItemStack result = new ItemStack(ModBlocks.NETHERITE_TANK_ITEM.get());
		assertUpgradeEligibility(storage, new StorageTierUpgradeRecipe(shaped(storage, result)),
				new StorageTierUpgradeShapelessRecipe(shapeless(storage, result)));
	}

	@Test
	void successfulTankTierUpgradesPreserveExactFluidMemory() {
		Fluids.WATER.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		FluidStack water = new FluidStack(Fluids.WATER, 1);
		water.set(DataComponents.CUSTOM_NAME, Component.literal("Remembered water"));
		ItemStack storage = new ItemStack(ModBlocks.DIAMOND_TANK_ITEM.get());
		storage.set(ModDataComponents.TANK_FLUID_MEMORY, SimpleFluidContent.copyOf(water));
		ItemStack target = new ItemStack(ModBlocks.NETHERITE_TANK_ITEM.get());
		CraftingInput input = CraftingInput.of(1, 1, List.of(storage));
		List<Recipe<CraftingInput>> recipes = List.of(new StorageTierUpgradeRecipe(shaped(storage, target)),
				new StorageTierUpgradeShapelessRecipe(shapeless(storage, target)));
		for (Recipe<CraftingInput> recipe : recipes) {
			assertTrue(recipe.matches(input, null));
			ItemStack result = recipe.assemble(input);
			assertTrue(result.is(target.getItem()));
			assertEquals(SimpleFluidContent.copyOf(water), result.get(ModDataComponents.TANK_FLUID_MEMORY));
		}
	}

	private static void assertUpgradeEligibility(ItemStack storage, Recipe<CraftingInput> shaped, Recipe<CraftingInput> shapeless) {
		CraftingInput input = CraftingInput.of(1, 1, List.of(storage));
		boolean shapedUnlinkedMatches = shaped.matches(input, null);
		boolean shapelessUnlinkedMatches = shapeless.matches(input, null);

		storage.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()));
		boolean shapedSecondaryMatches = shaped.matches(input, null);
		boolean shapelessSecondaryMatches = shapeless.matches(input, null);
		ItemStack shapedSecondaryResult = shaped.assemble(input);
		ItemStack shapelessSecondaryResult = shapeless.assemble(input);

		storage.set(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT, true);
		boolean shapedPrimaryMatches = shaped.matches(input, null);
		boolean shapelessPrimaryMatches = shapeless.matches(input, null);

		assertTrue(shapedUnlinkedMatches);
		assertTrue(shapelessUnlinkedMatches);
		assertFalse(shapedSecondaryMatches);
		assertFalse(shapelessSecondaryMatches);
		assertTrue(shapedSecondaryResult.isEmpty());
		assertTrue(shapelessSecondaryResult.isEmpty());
		assertTrue(shapedPrimaryMatches);
		assertTrue(shapelessPrimaryMatches);
	}

	private static ShapedRecipe shaped(ItemStack storage) {
		return shaped(storage, new ItemStack(ModBlocks.NETHERITE_CHEST_ITEM.get()));
	}

	private static ShapedRecipe shaped(ItemStack storage, ItemStack result) {
		return new ShapedRecipe(new Recipe.CommonInfo(true), new CraftingRecipe.CraftingBookInfo(CraftingBookCategory.MISC, ""),
				new ShapedRecipePattern(1, 1, List.of(Optional.of(Ingredient.of(storage.getItem()))), Optional.empty()),
				ItemStackTemplate.fromNonEmptyStack(result));
	}

	private static ShapelessRecipe shapeless(ItemStack storage) {
		return shapeless(storage, new ItemStack(ModBlocks.NETHERITE_CHEST_ITEM.get()));
	}

	private static ShapelessRecipe shapeless(ItemStack storage, ItemStack result) {
		return new ShapelessRecipe(new Recipe.CommonInfo(true), new CraftingRecipe.CraftingBookInfo(CraftingBookCategory.MISC, ""),
				ItemStackTemplate.fromNonEmptyStack(result), List.of(Ingredient.of(storage.getItem())));
	}
}
