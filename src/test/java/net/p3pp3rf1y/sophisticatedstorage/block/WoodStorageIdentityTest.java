package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.material.Fluids;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.util.ValueIOHelper;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.item.WoodStorageBlockItem;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class WoodStorageIdentityTest {
	private static final String SIGNLESS_WOOD = "example:SignlessWalnut";

	@BeforeAll
	static void bootstrap() throws ReflectiveOperationException {
		StorageLinkedCapabilitiesTest.bootstrapMinecraft();
	}

	@AfterAll
	static void clearConfig() {
		StorageLinkedCapabilitiesTest.clearConfig();
	}

	@Test
	void placementSaveLoadTierDataAndDropKeepExactUnknownName() {
		ChestBlock block = ModBlocks.CHEST.get();
		WoodStorageBlockEntity placed = (WoodStorageBlockEntity) block.newBlockEntity(BlockPos.ZERO, block.defaultBlockState());
		ItemStack item = WoodStorageBlockItem.setWoodTypeName(chestStack(), SIGNLESS_WOOD);
		block.setRenderBlockRenderProperties(item, placed);
		RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
		CompoundTag saved = ValueIOHelper.collectOutputToTag(registries, placed::saveAdditional);
		assertEquals(Optional.of(SIGNLESS_WOOD), saved.getString("woodType"));

		ChestBlock upgradedBlock = ModBlocks.COPPER_CHEST.get();
		WoodStorageBlockEntity upgraded = (WoodStorageBlockEntity) upgradedBlock.newBlockEntity(BlockPos.ZERO, upgradedBlock.defaultBlockState());
		upgraded.loadAdditional(ValueIOHelper.inputFromCompoundTag(registries, saved));
		assertEquals(Optional.of(SIGNLESS_WOOD), upgraded.getWoodTypeName());
		assertTrue(upgraded.getWoodType().isEmpty());
		ItemStack drop = new ItemStack(Holder.direct(ModBlocks.COPPER_CHEST_ITEM.get(), DataComponentMap.EMPTY));
		upgradedBlock.addNameWoodAndTintData(drop, upgraded);
		assertEquals(Optional.of(SIGNLESS_WOOD), WoodStorageBlockItem.getWoodTypeName(drop));
	}

	@ParameterizedTest
	@ValueSource(strings = {SIGNLESS_WOOD, "example:OtherSignlessWood"})
	void getStateForPlacementPairsOnlyMatchingWoodNames(String placedWood) {
		ChestBlock block = ModBlocks.CHEST.get();
		BlockPos pos = BlockPos.ZERO;
		BlockPos partnerPos = pos.west();
		BlockState partnerState = block.defaultBlockState().setValue(ChestBlock.FACING, Direction.SOUTH);
		ChestBlockEntity partner = (ChestBlockEntity) block.newBlockEntity(partnerPos, partnerState);
		partner.setWoodTypeName(SIGNLESS_WOOD);
		ServerLevel level = mock(ServerLevel.class);
		when(level.getFluidState(pos)).thenReturn(Fluids.EMPTY.defaultFluidState());
		when(level.getBlockState(partnerPos)).thenReturn(partnerState);
		when(level.getBlockState(pos.east())).thenReturn(Blocks.AIR.defaultBlockState());
		when(level.getBlockEntity(partnerPos, ModBlocks.CHEST_BLOCK_ENTITY_TYPE.get())).thenReturn(Optional.of(partner));
		BlockPlaceContext context = mock(BlockPlaceContext.class);
		when(context.getLevel()).thenReturn(level);
		when(context.getClickedPos()).thenReturn(pos);
		when(context.getHorizontalDirection()).thenReturn(Direction.NORTH);
		when(context.getClickedFace()).thenReturn(Direction.UP);
		ItemStack item = WoodStorageBlockItem.setWoodTypeName(chestStack(), placedWood);
		item.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()));
		when(context.getItemInHand()).thenReturn(item);

		BlockState placed = block.getStateForPlacement(context);

		assertEquals(SIGNLESS_WOOD.equals(placedWood) ? ChestType.LEFT : ChestType.SINGLE, placed.getValue(ChestBlock.TYPE));
	}

	private static ItemStack chestStack() {
		return new ItemStack(Holder.direct(ModBlocks.CHEST_ITEM.get(), DataComponentMap.EMPTY));
	}
}
