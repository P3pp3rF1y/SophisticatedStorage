package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackRenderInfo;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackWrapper;
import net.p3pp3rf1y.sophisticatedbackpacks.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedbackpacks.init.ModItems;
import net.p3pp3rf1y.sophisticatedbackpacks.upgrades.sleeping.SleepingBagDeployment;
import net.p3pp3rf1y.sophisticatedbackpacks.upgrades.sleeping.SleepingBagService;
import net.p3pp3rf1y.sophisticatedbackpacks.upgrades.sleeping.SleepingUpgradeItem;
import net.p3pp3rf1y.sophisticatedcore.util.RegistryHelper;
import net.p3pp3rf1y.sophisticatedstorage.compat.sb.SBCompat;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SleepingUpgradeDecorationTest {
	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		new SBCompat().setup();
	}

	@Test
	void getDecoratedPreviewStacksShowsBothFormsWhileResultRemainsUpgrade() {
		var table = new DecorationTableBlockEntity(BlockPos.ZERO, ModBlocks.DECORATION_TABLE.get().defaultBlockState());
		ItemStack upgrade = new ItemStack(ModItems.SLEEPING_UPGRADE.get());
		table.getStorageBlock().setStackInSlot(0, upgrade);

		try (MockedStatic<RegistryHelper> registry = mockStatic(RegistryHelper.class, CALLS_REAL_METHODS)) {
			registry.when(RegistryHelper::getRegistryAccess).thenReturn(Optional.of(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY)));

			List<ItemStack> defaultPreviews = table.getDecoratedPreviewStacks();
			table.setMainColor(0xB02E26);
			List<ItemStack> dyedPreviews = table.getDecoratedPreviewStacks();
			ItemStack result = table.getResult();

			assertPreviewColors(defaultPreviews, SleepingUpgradeItem.DEFAULT_COLOR);
			assertPreviewColors(dyedPreviews, 0xB02E26);
			assertTrue(result.is(ModItems.SLEEPING_UPGRADE.get()));
			assertEquals(0xB02E26, SleepingUpgradeItem.getColor(result));
			assertFalse(table.isAccentTintActive());
			assertEquals(SleepingUpgradeItem.DEFAULT_COLOR, SleepingUpgradeItem.getColor(upgrade));
		}
	}

	private void assertPreviewColors(List<ItemStack> previews, int color) {
		assertEquals(2, previews.size());
		assertTrue(previews.getFirst().is(ModItems.SLEEPING_BAG_PREVIEW.get()));
		assertEquals(color, SleepingUpgradeItem.getColor(previews.getFirst()));
		ItemStack backpack = previews.get(1);
		assertTrue(backpack.is(ModItems.BACKPACK.get()));
		assertEquals(BackpackWrapper.DEFAULT_MAIN_COLOR, BackpackItem.getMainColor(backpack));
		assertEquals(BackpackWrapper.DEFAULT_ACCENT_COLOR, BackpackItem.getAccentColor(backpack));
		assertTrue(SleepingBagService.hasRolledBag(BackpackRenderInfo.fromPhysicalStack(backpack)));
		assertEquals(color, BackpackRenderInfo.getSleepingBagColor(backpack));
	}

	@Test
	void getResultRefusesRecoloringDeployedUpgrade() {
		var table = new DecorationTableBlockEntity(BlockPos.ZERO, ModBlocks.DECORATION_TABLE.get().defaultBlockState());
		ItemStack upgrade = new ItemStack(ModItems.SLEEPING_UPGRADE.get());
		upgrade.set(ModDataComponents.SLEEPING_BAG_DEPLOYMENT,
				new SleepingBagDeployment(GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO), BlockPos.ZERO.south(2), Direction.SOUTH, UUID.randomUUID()));
		table.getStorageBlock().setStackInSlot(0, upgrade);

		table.setMainColor(0xFFFFFF);
		ItemStack result = table.getResult();

		assertFalse(table.areTintsActive());
		assertTrue(result.isEmpty());
		assertEquals(SleepingUpgradeItem.DEFAULT_COLOR, SleepingUpgradeItem.getColor(upgrade));
	}
}
