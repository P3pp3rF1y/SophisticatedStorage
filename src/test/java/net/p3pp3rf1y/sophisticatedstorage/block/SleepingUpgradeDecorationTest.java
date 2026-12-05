package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.registries.ForgeRegistries;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.BackpackItem;
import net.p3pp3rf1y.sophisticatedbackpacks.backpack.wrapper.BackpackRenderInfo;
import net.p3pp3rf1y.sophisticatedbackpacks.init.ModItems;
import net.p3pp3rf1y.sophisticatedbackpacks.upgrades.sleeping.SleepingBagDeployment;
import net.p3pp3rf1y.sophisticatedbackpacks.upgrades.sleeping.SleepingBagService;
import net.p3pp3rf1y.sophisticatedbackpacks.upgrades.sleeping.SleepingUpgradeItem;
import net.p3pp3rf1y.sophisticatedstorage.compat.sb.SBCompat;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class SleepingUpgradeDecorationTest {
	@BeforeAll
	static void bootstrap() throws ReflectiveOperationException {
		StorageTankTestBootstrap.bootstrapMinecraft();
		StorageTankTestBootstrap.registerDeferred(ModItems.ITEMS, ForgeRegistries.ITEMS, ModItems.BACKPACK, ModItems.SLEEPING_UPGRADE,
				ModItems.SLEEPING_BAG_PREVIEW);
		new SBCompat().setup();
	}

	@Test
	void getDecoratedPreviewStacksShowsBothFormsWhileResultRemainsUpgrade() {
		var table = new DecorationTableBlockEntity(BlockPos.ZERO, ModBlocks.DECORATION_TABLE.get().defaultBlockState());
		ItemStack upgrade = new ItemStack(ModItems.SLEEPING_UPGRADE.get());
		table.getStorageBlock().setStackInSlot(0, upgrade);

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

	private void assertPreviewColors(List<ItemStack> previews, int color) {
		assertEquals(2, previews.size());
		assertTrue(previews.get(0).is(ModItems.SLEEPING_BAG_PREVIEW.get()));
		assertEquals(color, SleepingUpgradeItem.getColor(previews.get(0)));
		ItemStack backpack = previews.get(1);
		assertTrue(backpack.is(ModItems.BACKPACK.get()));
		assertEquals(BackpackItem.DEFAULT_MAIN_COLOR, BackpackItem.getMainColor(backpack));
		assertEquals(BackpackItem.DEFAULT_ACCENT_COLOR, BackpackItem.getAccentColor(backpack));
		assertTrue(SleepingBagService.hasRolledBag(new BackpackRenderInfo(backpack, () -> () -> {
		})));
		assertEquals(color, BackpackRenderInfo.getSleepingBagRenderColor(backpack));
	}

	@Test
	void getResultRefusesRecoloringDeployedUpgrade() {
		var table = new DecorationTableBlockEntity(BlockPos.ZERO, ModBlocks.DECORATION_TABLE.get().defaultBlockState());
		ItemStack upgrade = new ItemStack(ModItems.SLEEPING_UPGRADE.get());
		SleepingBagDeployment deployment = new SleepingBagDeployment(GlobalPos.of(Level.OVERWORLD, BlockPos.ZERO), BlockPos.ZERO.south(2), Direction.SOUTH,
				UUID.randomUUID());
		upgrade.addTagElement("sleepingBagDeployment", SleepingBagDeployment.CODEC.encodeStart(NbtOps.INSTANCE, deployment).result().orElseThrow());
		table.getStorageBlock().setStackInSlot(0, upgrade);

		table.setMainColor(0xFFFFFF);
		ItemStack result = table.getResult();

		assertFalse(table.areTintsActive());
		assertTrue(result.isEmpty());
		assertEquals(SleepingUpgradeItem.DEFAULT_COLOR, SleepingUpgradeItem.getColor(upgrade));
	}
}
