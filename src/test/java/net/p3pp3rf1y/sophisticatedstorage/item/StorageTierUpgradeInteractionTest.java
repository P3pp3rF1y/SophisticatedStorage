package net.p3pp3rf1y.sophisticatedstorage.item;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.p3pp3rf1y.sophisticatedstorage.block.BarrelBlockEntity;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StorageTierUpgradeInteractionTest {
	@ParameterizedTest
	@EnumSource(BlockedState.class)
	void tryUpgradeStoragePreservesPassAndReportsTheBlockedState(BlockedState state) {
		StorageTierUpgradeItem upgrade = ModItems.BASIC_TO_IRON_TIER_UPGRADE.get();
		ItemStack stack = mock(ItemStack.class);
		Level level = mock(Level.class);
		BlockPos pos = new BlockPos(4, 70, 8);
		BarrelBlockEntity storage = mock(BarrelBlockEntity.class);
		when(level.getBlockEntity(pos)).thenReturn(storage);
		when(storage.isPacked()).thenReturn(state == BlockedState.PACKED);
		when(storage.isOpen()).thenReturn(state == BlockedState.OPEN);
		List<Component> failures = new ArrayList<>();

		InteractionResult result = upgrade.tryUpgradeStorage(stack, level, pos, ModBlocks.BARREL.get().defaultBlockState(), null, Component.literal("Upgrade"),
				failures::add);

		assertEquals(InteractionResult.PASS, result);
		assertEquals(List.of(Component.translatable("gui.sophisticatedstorage.status." + state.messageKey)), failures);
		verify(stack, never()).shrink(anyInt());
	}

	private enum BlockedState {
		OPEN("tier_upgrade_open_storage"), PACKED("tier_upgrade_packed_storage");

		private final String messageKey;

		BlockedState(String messageKey) {
			this.messageKey = messageKey;
		}
	}
}
