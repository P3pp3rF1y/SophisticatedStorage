package net.p3pp3rf1y.sophisticatedstorage.block;

import com.mojang.datafixers.DataFixer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ReloadableServerRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.SavedDataStorage;
import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.transfer.ResourceHandlerUtil;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.inventory.ContainerContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointRole;
import net.p3pp3rf1y.sophisticatedcore.settings.nosort.NoSortSettingsCategory;
import net.p3pp3rf1y.sophisticatedcore.util.RegistryHelper;
import net.p3pp3rf1y.sophisticatedcore.util.ValueIOHelper;
import net.p3pp3rf1y.sophisticatedstorage.Config;
import net.p3pp3rf1y.sophisticatedstorage.data.CopyStorageDataFunction;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import net.p3pp3rf1y.sophisticatedstorage.item.ChestBlockItem;
import net.p3pp3rf1y.sophisticatedstorage.item.StorageBlockItem;
import net.p3pp3rf1y.sophisticatedstorage.item.WoodStorageBlockItem;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.MockedStatic;

import java.nio.file.Path;
import java.util.HashSet;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PackedDoubleChestLootTest {
	private static final int MAIN_TINT = 0x345678;
	private static final int ACCENT_TINT = 0xabcdef;
	private static final int STACK_COUNT = 19;
	private final Set<UUID> storedDrops = new HashSet<>();
	private MockedStatic<RegistryHelper> registryMock;

	@BeforeAll
	static void bootstrap() throws ReflectiveOperationException {
		StorageLinkedCapabilitiesTest.bootstrapMinecraft();
		Items.DIAMOND.builtInRegistryHolder().bindComponents(DataComponentMap.builder().set(DataComponents.MAX_STACK_SIZE, 64).build());
		ModBlocks.GOLD_CHEST_ITEM.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
		ModItems.STACK_UPGRADE_TIER_1.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
	}

	@BeforeEach
	void initializeRegistry() {
		registryMock = mockStatic(RegistryHelper.class, CALLS_REAL_METHODS);
		registryMock.when(RegistryHelper::getRegistryAccess).thenReturn(Optional.of(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY)));
	}

	@AfterEach
	void resetDropStorageAndConfig() {
		ItemContentsStorage itemContentsStorage = ItemContentsStorage.get();
		storedDrops.forEach(uuid -> {
			itemContentsStorage.removeContents(uuid);
			itemContentsStorage.removeAddtionalBeData(uuid);
		});
		Config.COMMON.dropPacked.set(false);
		registryMock.close();
	}

	@AfterAll
	static void clearConfig() {
		StorageLinkedCapabilitiesTest.unloadServerConfig();
	}

	@Test
	void addDropDataSnapshotsMainContentsForEarlyLootFromTheNonMainHalf() {
		Fixture fixture = new Fixture();
		int slot = fillChest(fixture.main);
		UUID mainUuid = fixture.main.getStorageWrapper().getContentsUuid().orElseThrow();

		ItemStack drop = applyLootFunction(fixture.level, fixture.nonMain);

		assertPackedContents(drop, fixture.main, slot, true);
		assertEquals(mainUuid, dropUuid(drop));
	}

	@Test
	void addDropDataKeepsQueriedHalfAppearanceAndTierForEarlyLoot() {
		Fixture fixture = new Fixture();

		ItemStack drop = applyLootFunction(fixture.level, fixture.nonMain);

		assertEquals(fixture.nonMain.getCustomName(), drop.getHoverName());
		assertEquals(WoodType.BIRCH, WoodStorageBlockItem.getWoodType(drop).orElseThrow());
		assertEquals(MAIN_TINT, StorageBlockItem.getMainColorFromComponentHolder(drop).orElseThrow());
		assertEquals(ACCENT_TINT, StorageBlockItem.getAccentColorFromComponentHolder(drop).orElseThrow());
		assertFalse(StorageBlockItem.showsTier(drop));
	}

	@Test
	void addDropDataLeavesLiveInventoryAndUpgradesOnTheMainHalf() {
		Fixture fixture = new Fixture();
		int slot = fillChest(fixture.main);

		applyLootFunction(fixture.level, fixture.nonMain);

		assertStoredStacks(fixture.main.getStorageWrapper(), slot);
		assertTrue(ResourceHandlerUtil.isEmpty(fixture.nonMain.getStorageWrapper().getInventoryHandler()));
		assertTrue(ResourceHandlerUtil.isEmpty(fixture.nonMain.getStorageWrapper().getUpgradeHandler()));
	}

	@Test
	void addDropDataReusesMainUuidAcrossEarlyDrops() {
		Fixture fixture = new Fixture();
		UUID mainUuid = fixture.main.getStorageWrapper().getContentsUuid().orElseThrow();

		ItemStack drop = applyLootFunction(fixture.level, fixture.nonMain);
		ItemStack repeatedDrop = applyLootFunction(fixture.level, fixture.nonMain);

		assertEquals(mainUuid, dropUuid(drop));
		assertEquals(mainUuid, dropUuid(repeatedDrop));
	}

	@Test
	void addDropDataDetachesSavedSettingsFromLiveMainSettings() {
		Fixture fixture = new Fixture();
		int slot = 0;
		NoSortSettingsCategory noSort = fixture.main.getStorageWrapper().getSettingsHandler().getTypeCategory(NoSortSettingsCategory.class);
		noSort.selectSlot(slot);

		ItemStack drop = applyLootFunction(fixture.level, fixture.nonMain);
		noSort.unselectSlot(slot);

		assertTrue(loadDropWrapper(drop, fixture.main).getSettingsHandler().getTypeCategory(NoSortSettingsCategory.class).isSlotSelected(slot));
	}

	@ParameterizedTest
	@EnumSource(value = ChestType.class, names = {"LEFT", "RIGHT"})
	void getCloneItemStackUsesLiveMainContentsAndUuidForEitherHalf(ChestType type) {
		Fixture fixture = new Fixture();
		ChestBlockEntity queriedHalf = type == ChestType.LEFT ? fixture.nonMain : fixture.main;
		int slot = fillChest(fixture.main);
		UUID mainUuid = fixture.main.getStorageWrapper().getContentsUuid().orElseThrow();

		ItemStack clone = cloneStack(fixture, queriedHalf);

		assertPackedContents(clone, fixture.main, slot, true);
		assertEquals(mainUuid, dropUuid(clone));
	}

	@Test
	void getCloneItemStackKeepsTheQueriedNonMainHalfName() {
		Fixture fixture = new Fixture();

		ItemStack clone = cloneStack(fixture, fixture.nonMain);

		assertEquals(fixture.nonMain.getCustomName(), clone.getHoverName());
	}

	@ParameterizedTest
	@EnumSource(value = ChestType.class, names = {"LEFT", "RIGHT"})
	void getCloneItemStackLeavesLiveInventoryAndUpgradesOnTheMainHalf(ChestType type) {
		Fixture fixture = new Fixture();
		ChestBlockEntity queriedHalf = type == ChestType.LEFT ? fixture.nonMain : fixture.main;
		int slot = fillChest(fixture.main);

		cloneStack(fixture, queriedHalf);

		assertStoredStacks(fixture.main.getStorageWrapper(), slot);
		assertTrue(ResourceHandlerUtil.isEmpty(fixture.nonMain.getStorageWrapper().getInventoryHandler()));
		assertTrue(ResourceHandlerUtil.isEmpty(fixture.nonMain.getStorageWrapper().getUpgradeHandler()));
	}

	@Test
	void addDropDataUsesThePreparedHalfAfterPlayerWillDestroy() {
		Fixture fixture = new Fixture();
		int slot = fillChest(fixture.main);

		fixture.block.playerWillDestroy(fixture.level, fixture.nonMain.getBlockPos(), fixture.nonMain.getBlockState(), mock(ServerPlayer.class));

		assertTrue(ResourceHandlerUtil.isEmpty(fixture.main.getStorageWrapper().getInventoryHandler()));
		assertTrue(ResourceHandlerUtil.isEmpty(fixture.main.getStorageWrapper().getUpgradeHandler()));

		ItemStack drop = applyLootFunction(fixture.level, fixture.nonMain);

		assertPackedContents(drop, fixture.nonMain, slot, true);
	}

	@ParameterizedTest
	@EnumSource(value = ChestType.class, names = {"SINGLE", "RIGHT"})
	void addDropDataKeepsOrdinaryPackedLootForSingleAndMainChests(ChestType type) {
		Fixture fixture = new Fixture();
		ChestBlockEntity source = type == ChestType.SINGLE ? fixture.chest(BlockPos.ZERO.above(), type) : fixture.main;
		int slot = fillChest(source);

		ItemStack drop = applyLootFunction(fixture.level, source);

		assertPackedContents(drop, source, slot, type != ChestType.SINGLE);
	}

	@Test
	void addDropDataDoesNotEnableEarlyPackedLootForUnpackedChests() {
		Fixture fixture = new Fixture();
		fillChest(fixture.main);
		fixture.main.setPacked(false);
		fixture.nonMain.setPacked(false);
		Config.COMMON.dropPacked.set(true);

		ItemStack drop = applyLootFunction(fixture.level, fixture.nonMain);

		assertFalse(WoodStorageBlockItem.isPacked(drop));
		assertFalse(ChestBlockItem.isDoubleChest(drop));
		assertFalse(drop.has(ModCoreDataComponents.STORAGE_UUID));
	}

	@Test
	void addDropDataKeepsAppearanceOnlyForTheNonMainHalfOfALinkedSecondaryChest(@TempDir Path dataPath) {
		Fixture fixture = new Fixture();
		MinecraftServer server = fixture.level.getServer();
		when(server.getLevel(Level.OVERWORLD)).thenReturn(fixture.level);
		when(server.getWorldPath(LevelResource.DATA)).thenReturn(dataPath);
		fixture.main.installLinkedStorageBinding(new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID()), null,
				LinkedStorageEndpointRole.SECONDARY);

		ItemStack drop;
		try (SavedDataStorage storage = new SavedDataStorage(fixture.level, dataPath, mock(DataFixer.class), fixture.level.registryAccess())) {
			when(fixture.level.getDataStorage()).thenReturn(storage);
			drop = applyLootFunction(fixture.level, fixture.nonMain);
		}

		assertEquals(fixture.nonMain.getCustomName(), drop.getHoverName());
		assertFalse(WoodStorageBlockItem.isPacked(drop));
		assertFalse(ChestBlockItem.isDoubleChest(drop));
		assertFalse(StorageBlockEntity.hasLinkedStorageEndpoint(drop));
		assertFalse(drop.has(ModCoreDataComponents.STORAGE_UUID));
	}

	private ItemStack applyLootFunction(ServerLevel level, ChestBlockEntity chest) {
		LootParams params = new LootParams.Builder(level).withParameter(LootContextParams.BLOCK_STATE, chest.getBlockState())
				.withParameter(LootContextParams.BLOCK_ENTITY, chest).withParameter(LootContextParams.ORIGIN, Vec3.atCenterOf(chest.getBlockPos()))
				.withParameter(LootContextParams.TOOL, ItemStack.EMPTY).create(LootContextParamSets.BLOCK);
		LootContext context = new LootContext.Builder(params).withOptionalRandomSeed(1).create(Optional.empty());
		ItemStack drop = CopyStorageDataFunction.builder().build().apply(new ItemStack(ModBlocks.GOLD_CHEST_ITEM.get()), context);
		Optional.ofNullable(drop.get(ModCoreDataComponents.STORAGE_UUID)).ifPresent(storedDrops::add);
		return drop;
	}

	private ItemStack cloneStack(Fixture fixture, ChestBlockEntity chest) {
		BlockPos pos = chest.getBlockPos();
		ItemStack clone = fixture.block.getCloneItemStack(fixture.level, pos, chest.getBlockState(), true, mock(ServerPlayer.class));
		Optional.ofNullable(clone.get(ModCoreDataComponents.STORAGE_UUID)).ifPresent(storedDrops::add);
		return clone;
	}

	private static int fillChest(ChestBlockEntity chest) {
		StorageWrapper wrapper = chest.getStorageWrapper();
		int baseSlots = wrapper.getInventoryHandler().size();
		wrapper.getUpgradeHandler();
		if (chest.getBlockState().getValue(ChestBlock.TYPE) == ChestType.RIGHT) {
			wrapper.changeSize(baseSlots, 0);
		}
		int slot = wrapper.getInventoryHandler().size() - 1;
		wrapper.getInventoryHandler().setStackInSlot(slot, new ItemStack(Items.DIAMOND, STACK_COUNT));
		wrapper.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()));
		return slot;
	}

	private static void assertPackedContents(ItemStack drop, ChestBlockEntity source, int slot, boolean doubleChest) {
		assertTrue(WoodStorageBlockItem.isPacked(drop));
		assertEquals(doubleChest, ChestBlockItem.isDoubleChest(drop));
		assertEquals(source.getStorageWrapper().getInventoryHandler().size(), StorageBlockItem.getNumberOfInventorySlots(drop));
		assertEquals(source.getStorageWrapper().getUpgradeHandler().size(), StorageBlockItem.getNumberOfUpgradeSlots(drop));
		assertStoredStacks(loadDropWrapper(drop, source), slot);
	}

	private static UUID dropUuid(ItemStack drop) {
		return Optional.ofNullable(drop.get(ModCoreDataComponents.STORAGE_UUID)).orElseThrow();
	}

	private static StorageWrapper loadDropWrapper(ItemStack drop, ChestBlockEntity source) {
		ItemContentsStorage itemContentsStorage = ItemContentsStorage.get();
		UUID uuid = dropUuid(drop);
		CompoundTag wrapperData = itemContentsStorage.findAdditionalBeData(uuid).orElseThrow().getCompound(StorageBlockEntity.STORAGE_WRAPPER).orElseThrow()
				.copy();
		ContainerContents contents = itemContentsStorage.findContents(uuid).orElseThrow();
		RegistryAccess.Frozen registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
		Tag contentsTag = ContainerContents.CODEC.encodeStart(RegistryOps.create(NbtOps.INSTANCE, registries), contents).getOrThrow();
		wrapperData.put(StorageWrapper.CONTENTS, contentsTag);
		StorageWrapper restored = new ChestBlockEntity(BlockPos.ZERO, source.getBlockState()).getStorageWrapper();
		restored.deserialize(ValueIOHelper.inputFromCompoundTag(registries, wrapperData));
		return restored;
	}

	private static void assertStoredStacks(StorageWrapper wrapper, int slot) {
		ItemStack inventoryStack = wrapper.getInventoryHandler().getStackInSlot(slot);
		assertTrue(inventoryStack.is(Items.DIAMOND));
		assertEquals(STACK_COUNT, inventoryStack.getCount());
		assertTrue(wrapper.getUpgradeHandler().getStackInSlot(0).is(ModItems.STACK_UPGRADE_TIER_1.get()));
	}

	private static class Fixture {
		private final ServerLevel level = mock(ServerLevel.class);
		private final ChestBlock block = ModBlocks.GOLD_CHEST.get();
		private final ChestBlockEntity nonMain;
		private final ChestBlockEntity main;

		Fixture() {
			RegistryAccess.Frozen registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
			MinecraftServer server = mock(MinecraftServer.class);
			when(server.reloadableRegistries()).thenReturn(new ReloadableServerRegistries.Holder(registries));
			when(level.getServer()).thenReturn(server);
			when(level.registryAccess()).thenReturn(registries);
			when(level.getBlockState(any(BlockPos.class))).thenReturn(Blocks.AIR.defaultBlockState());
			// The visually right half (facing the chest) is ChestType.LEFT.
			nonMain = chest(BlockPos.ZERO, ChestType.LEFT);
			nonMain.setCustomName(Component.literal("Right half"));
			nonMain.setWoodType(WoodType.BIRCH);
			nonMain.getStorageWrapper().setColors(MAIN_TINT, ACCENT_TINT);
			nonMain.toggleTierVisiblity();
			main = chest(BlockPos.ZERO.relative(ChestBlock.getConnectedDirection(nonMain.getBlockState())), ChestType.RIGHT);
			main.setCustomName(Component.literal("Main half"));
			main.setWoodType(WoodType.SPRUCE);
		}

		private ChestBlockEntity chest(BlockPos pos, ChestType type) {
			BlockState state = block.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH).setValue(ChestBlock.TYPE, type);
			ChestBlockEntity chest = new ChestBlockEntity(pos, state);
			chest.setLevel(level);
			chest.setPacked(true);
			when(level.getBlockState(pos)).thenReturn(state);
			when(level.getBlockEntity(pos)).thenReturn(chest);
			when(level.getBlockEntity(pos, ModBlocks.CHEST_BLOCK_ENTITY_TYPE.get())).thenCallRealMethod();
			return chest;
		}
	}
}
