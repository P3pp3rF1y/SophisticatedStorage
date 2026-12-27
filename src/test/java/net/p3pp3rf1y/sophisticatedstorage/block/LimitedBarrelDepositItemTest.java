package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.p3pp3rf1y.sophisticatedcore.inventory.InventoryHandler;
import net.p3pp3rf1y.sophisticatedcore.settings.SettingsHandler;
import net.p3pp3rf1y.sophisticatedcore.settings.memory.MemorySettingsCategory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.*;

class LimitedBarrelDepositItemTest {
	private static final int SLOT = 1;

	@BeforeAll
	static void setup() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		Items.DIAMOND_SWORD.builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
	}

	@Test
	void depositItemKeepsItemInHandWhenNothingEndsUpInEmptySlot() {
		InventoryHandler inventory = mock(InventoryHandler.class);
		when(inventory.getResource(SLOT)).thenReturn(ItemResource.EMPTY);
		MemorySettingsCategory memorySettings = mock(MemorySettingsCategory.class);
		LimitedBarrelBlockEntity barrel = lockedBarrel(inventory, memorySettings);
		Player player = mock(Player.class);

		boolean result = barrel.depositItem(player, InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_SWORD), SLOT);

		assertFalse(result);
		verify(player, never()).setItemInHand(any(), any());
		verify(memorySettings, never()).selectSlot(SLOT);
	}

	@Test
	void depositItemTakesItemFromHandWhenItEndsUpInEmptySlot() {
		ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
		InventoryHandler inventory = mock(InventoryHandler.class);
		when(inventory.getResource(SLOT)).thenReturn(ItemResource.EMPTY, ItemResource.of(sword));
		MemorySettingsCategory memorySettings = mock(MemorySettingsCategory.class);
		LimitedBarrelBlockEntity barrel = lockedBarrel(inventory, memorySettings);
		Player player = mock(Player.class);

		boolean result = barrel.depositItem(player, InteractionHand.MAIN_HAND, sword, SLOT);

		assertTrue(result);
		verify(player).setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
		verify(memorySettings).selectSlot(SLOT);
	}

	private static LimitedBarrelBlockEntity lockedBarrel(InventoryHandler inventory, MemorySettingsCategory memorySettings) {
		when(inventory.insertItemOnlyToSlot(eq(SLOT), any())).thenReturn(ItemStack.EMPTY);
		SettingsHandler settings = mock(SettingsHandler.class);
		when(settings.getTypeCategory(MemorySettingsCategory.class)).thenReturn(memorySettings);
		StorageWrapper wrapper = mock(StorageWrapper.class);
		when(wrapper.getInventoryHandler()).thenReturn(inventory);
		when(wrapper.getSettingsHandler()).thenReturn(settings);
		ServerLevel level = mock(ServerLevel.class);
		when(level.getGameTime()).thenReturn(100L);
		LimitedBarrelBlockEntity barrel = mock(LimitedBarrelBlockEntity.class, CALLS_REAL_METHODS);
		doReturn(level).when(barrel).getLevel();
		doReturn(wrapper).when(barrel).getStorageWrapper();
		doReturn(true).when(barrel).isLocked();
		return barrel;
	}
}
