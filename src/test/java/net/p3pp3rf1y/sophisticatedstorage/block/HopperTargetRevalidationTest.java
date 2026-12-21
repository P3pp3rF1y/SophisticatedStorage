package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.ICapabilityInvalidationListener;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.controller.IControllerBoundable;
import net.p3pp3rf1y.sophisticatedcore.inventory.ITrackedContentsItemResourceHandler;
import net.p3pp3rf1y.sophisticatedcore.settings.SettingsHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeHandler;
import net.p3pp3rf1y.sophisticatedcore.util.ValueIOHelper;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import net.p3pp3rf1y.sophisticatedstorage.upgrades.hopper.HopperUpgradeItem;
import net.p3pp3rf1y.sophisticatedstorage.upgrades.hopper.HopperUpgradeWrapper;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.AdditionalAnswers.delegatesTo;
import static org.mockito.Mockito.*;

class HopperTargetRevalidationTest {
	private static final BlockPos ORIGIN = BlockPos.ZERO;
	private static final Direction SIDE = Direction.SOUTH;
	private static final BlockPos ADJACENT = ORIGIN.relative(SIDE);

	@BeforeAll
	static void bootstrap() {
		SharedConstants.tryDetectVersion();
		Bootstrap.bootStrap();
		ModItems.HOPPER_UPGRADE.get().builtInRegistryHolder().bindComponents(DataComponentMap.EMPTY);
	}

	@Test
	void tickReusesRoutingAndRefreshesInvalidatedCapabilityOnlyAtCooldown() {
		Fixture fixture = fixture(Blocks.BARREL.defaultBlockState());
		ResourceHandler<ItemResource> before = handler();
		ResourceHandler<ItemResource> after = handler();
		fixture.provide(ADJACENT, before);
		fixture.tick(0);
		fixture.tick(fixture.cooldown());
		verify(before, times(2)).size();
		verify(fixture.level()).getCapability(Capabilities.Item.BLOCK, ADJACENT, SIDE.getOpposite());
		verify(fixture.level()).getBlockEntity(ADJACENT, ModBlocks.STORAGE_INPUT_BLOCK_ENTITY_TYPE.get());

		fixture.provide(ADJACENT, after);
		clearInvocations(fixture.level());
		fixture.invalidate(ADJACENT);
		verifyNoInteractions(fixture.level());
		fixture.tick(fixture.cooldown() + 1);
		verifyNoInteractions(after);
		verify(fixture.level(), never()).getBlockEntity(any(BlockPos.class), eq(ModBlocks.STORAGE_INPUT_BLOCK_ENTITY_TYPE.get()));
		fixture.tick(2 * fixture.cooldown());
		verify(after).size();
	}

	@Test
	void tickCachesMissingCapabilitiesAndRearmsAfterAppearanceRemovalAndReappearance() {
		Fixture fixture = fixture(Blocks.BARREL.defaultBlockState());
		ResourceHandler<ItemResource> first = handler();
		ResourceHandler<ItemResource> second = handler();
		fixture.tick(0);
		fixture.tick(fixture.cooldown());
		verify(fixture.level()).getCapability(Capabilities.Item.BLOCK, ADJACENT, SIDE.getOpposite());
		verify(fixture.level()).getBlockEntity(ADJACENT, ModBlocks.STORAGE_INPUT_BLOCK_ENTITY_TYPE.get());

		fixture.provide(ADJACENT, first);
		fixture.invalidate(ADJACENT);
		fixture.tick(2 * fixture.cooldown());
		fixture.provide(ADJACENT, null);
		fixture.invalidate(ADJACENT);
		fixture.tick(3 * fixture.cooldown());
		fixture.provide(ADJACENT, second);
		fixture.invalidate(ADJACENT);
		fixture.tick(4 * fixture.cooldown());

		verify(first).size();
		verify(second).size();
		verify(fixture.level(), times(4)).getCapability(Capabilities.Item.BLOCK, ADJACENT, SIDE.getOpposite());
	}

	@Test
	void tickRebuildsInputRoutesAfterPhysicalInvalidationForLinkUnlinkAndRelink() {
		Fixture fixture = fixture(Blocks.BARREL.defaultBlockState());
		BlockPos controller1 = ORIGIN.above(3);
		BlockPos controller2 = ORIGIN.above(4);
		ResourceHandler<ItemResource> first = handler();
		ResourceHandler<ItemResource> direct = handler();
		ResourceHandler<ItemResource> second = handler();
		fixture.provide(controller1, first);
		fixture.provide(controller2, second);
		fixture.tick(0); // cached missing direct capability

		StorageInputBlockEntity port = mock(StorageInputBlockEntity.class);
		when(fixture.level().getBlockEntity(ADJACENT, ModBlocks.STORAGE_INPUT_BLOCK_ENTITY_TYPE.get())).thenReturn(Optional.of(port));
		when(port.getControllerPos()).thenReturn(Optional.of(controller1));
		fixture.invalidate(ADJACENT);
		fixture.tick(fixture.cooldown());
		verify(first).size();
		fixture.tick(2 * fixture.cooldown());
		verify(port).getControllerPos();

		fixture.provide(ADJACENT, direct);
		when(port.getControllerPos()).thenReturn(Optional.empty());
		fixture.invalidate(ADJACENT);
		fixture.tick(3 * fixture.cooldown());
		verify(direct).size();
		when(port.getControllerPos()).thenReturn(Optional.of(controller2));
		fixture.invalidate(ADJACENT);
		fixture.tick(4 * fixture.cooldown());
		verify(second).size();
		verify(first, times(2)).size();
		verify(direct, times(1)).size();
		verify(fixture.level(), times(4)).getCapability(Capabilities.Item.BLOCK, ADJACENT, SIDE.getOpposite());
	}

	@Test
	void tickRefreshesAReplacedControllerHandler() {
		Fixture fixture = fixture(Blocks.BARREL.defaultBlockState());
		fixture.hopper().setPullingFrom(SIDE, false);
		fixture.hopper().setPushingTo(SIDE, true);
		fixture.inventory().set(0, resource(), 12);
		BlockPos controller = ORIGIN.above(3);
		StorageInputBlockEntity port = mock(StorageInputBlockEntity.class);
		when(fixture.level().getBlockEntity(ADJACENT, ModBlocks.STORAGE_INPUT_BLOCK_ENTITY_TYPE.get())).thenReturn(Optional.of(port));
		when(port.getControllerPos()).thenReturn(Optional.of(controller));
		ItemStacksResourceHandler first = inventory(0);
		ItemStacksResourceHandler second = inventory(0);
		fixture.provide(controller, first);
		fixture.tick(0);

		fixture.provide(controller, second);
		fixture.invalidate(controller);
		fixture.tick(fixture.cooldown());

		assertEquals(4, first.getAmountAsLong(0));
		assertEquals(4, second.getAmountAsLong(0));
		assertEquals(4, fixture.inventory().getAmountAsLong(0));
		verify(port, times(2)).getControllerPos();
		verify(fixture.level(), times(2)).getCapability(Capabilities.Item.BLOCK, controller, SIDE.getOpposite());
	}

	@Test
	void tickDoesNotExtractFromAControllerThroughItsInput() {
		Fixture fixture = fixture(Blocks.BARREL.defaultBlockState());
		BlockPos controller = ORIGIN.above(3);
		StorageInputBlockEntity port = mock(StorageInputBlockEntity.class);
		when(fixture.level().getBlockEntity(ADJACENT, ModBlocks.STORAGE_INPUT_BLOCK_ENTITY_TYPE.get())).thenReturn(Optional.of(port));
		when(port.getControllerPos()).thenReturn(Optional.of(controller));
		ItemStacksResourceHandler source = inventory(7);
		fixture.provide(controller, source);

		fixture.tick(0);

		assertEquals(7, source.getAmountAsLong(0));
		assertEquals(0, fixture.inventory().getAmountAsLong(0));
	}

	@Test
	void tickPushesThroughRelinkedInputAtNormalCooldownAndTransferLimit() {
		Fixture fixture = fixture(Blocks.BARREL.defaultBlockState());
		fixture.hopper().setPullingFrom(SIDE, false);
		fixture.hopper().setPushingTo(SIDE, true);
		fixture.inventory().set(0, resource(), 12);
		BlockPos controller1 = ORIGIN.above(3);
		BlockPos controller2 = ORIGIN.above(4);
		ItemStacksResourceHandler first = inventory(0);
		ItemStacksResourceHandler second = inventory(0);
		fixture.provide(controller1, first);
		fixture.provide(controller2, second);
		StorageInputBlockEntity port = new StorageInputBlockEntity(ADJACENT, ModBlocks.STORAGE_INPUT.get().defaultBlockState());
		port.setLevel(fixture.level());
		when(fixture.level().getBlockEntity(ADJACENT, ModBlocks.STORAGE_INPUT_BLOCK_ENTITY_TYPE.get())).thenReturn(Optional.of(port));
		when(fixture.level().getCapability(Capabilities.Item.BLOCK, ADJACENT, SIDE.getOpposite()))
				.thenAnswer(ignored -> port.getExternalItemResourceHandler(SIDE.getOpposite()));
		when(fixture.level().getCapability(Capabilities.Item.BLOCK, controller1, (Direction) null)).thenReturn(first);
		when(fixture.level().getCapability(Capabilities.Item.BLOCK, controller2, (Direction) null)).thenReturn(second);
		doAnswer(invocation -> {
			BlockPos pos = invocation.getArgument(0);
			if (fixture.listeners().containsKey(pos)) {
				fixture.invalidate(pos);
			}
			return null;
		}).when(fixture.level()).invalidateCapabilities(any(BlockPos.class));
		port.setControllerPos(controller1);
		ResourceHandler<ItemResource> physicalInput = spy(port.getExternalItemResourceHandler(SIDE.getOpposite()));
		when(fixture.level().getCapability(Capabilities.Item.BLOCK, ADJACENT, SIDE.getOpposite())).thenReturn(physicalInput);
		fixture.tick(0);

		port.setControllerPos(controller2);
		fixture.tick(1);
		assertEquals(0, second.getAmountAsLong(0));
		fixture.tick(fixture.cooldown());

		assertEquals(4, first.getAmountAsLong(0));
		assertEquals(4, second.getAmountAsLong(0));
		assertEquals(4, fixture.inventory().getAmountAsLong(0));
		verify(fixture.level(), times(2)).invalidateCapabilities(ADJACENT);
		verifyNoInteractions(physicalInput);
	}

	@Test
	void tickRefreshesInputAfterLiveDataRetarget() {
		InputRoute route = inputRoute();
		ResourceHandler<ItemResource> firstInput = route.port().getExternalItemResourceHandler(SIDE.getOpposite());
		CompoundTag retargeted = new CompoundTag();
		retargeted.store(IControllerBoundable.CONTROLLER_POS, BlockPos.CODEC, route.secondController());

		route.port().loadAdditional(ValueIOHelper.inputFromCompoundTag(route.registries(), retargeted));
		route.fixture().tick(1);
		assertEquals(0, route.second().getAmountAsLong(0));
		route.fixture().tick(route.fixture().cooldown());

		assertNotSame(firstInput, route.port().getExternalItemResourceHandler(SIDE.getOpposite()));
		assertEquals(4, route.first().getAmountAsLong(0));
		assertEquals(4, route.second().getAmountAsLong(0));
	}

	@Test
	void tickStopsPushingAfterLiveDataRemovesTheController() {
		InputRoute route = inputRoute();

		route.port().loadAdditional(ValueIOHelper.inputFromCompoundTag(route.registries(), new CompoundTag()));
		route.fixture().tick(route.fixture().cooldown());

		assertTrue(route.port().getControllerPos().isEmpty());
		assertNull(route.port().getExternalItemResourceHandler(SIDE.getOpposite()));
		assertEquals(4, route.first().getAmountAsLong(0));
		assertEquals(0, route.second().getAmountAsLong(0));
		assertEquals(8, route.fixture().inventory().getAmountAsLong(0));
		verify(route.fixture().level(), times(2)).invalidateCapabilities(ADJACENT);
	}

	private static InputRoute inputRoute() {
		Fixture fixture = fixture(Blocks.BARREL.defaultBlockState());
		fixture.hopper().setPullingFrom(SIDE, false);
		fixture.hopper().setPushingTo(SIDE, true);
		fixture.inventory().set(0, resource(), 12);
		BlockPos controller1 = ORIGIN.above(3);
		BlockPos controller2 = ORIGIN.above(4);
		ItemStacksResourceHandler first = inventory(0);
		ItemStacksResourceHandler second = inventory(0);
		fixture.provide(controller1, first);
		fixture.provide(controller2, second);
		when(fixture.level().getCapability(Capabilities.Item.BLOCK, controller1, (Direction) null)).thenReturn(first);
		when(fixture.level().getCapability(Capabilities.Item.BLOCK, controller2, (Direction) null)).thenReturn(second);
		StorageInputBlockEntity port = new StorageInputBlockEntity(ADJACENT, ModBlocks.STORAGE_INPUT.get().defaultBlockState());
		port.setLevel(fixture.level());
		when(fixture.level().getBlockEntity(ADJACENT, ModBlocks.STORAGE_INPUT_BLOCK_ENTITY_TYPE.get())).thenReturn(Optional.of(port));
		when(fixture.level().getCapability(Capabilities.Item.BLOCK, ADJACENT, SIDE.getOpposite()))
				.thenAnswer(ignored -> port.getExternalItemResourceHandler(SIDE.getOpposite()));
		doAnswer(invocation -> {
			BlockPos pos = invocation.getArgument(0);
			if (fixture.listeners().containsKey(pos)) {
				fixture.invalidate(pos);
			}
			return null;
		}).when(fixture.level()).invalidateCapabilities(any(BlockPos.class));
		port.setControllerPos(controller1);
		fixture.tick(0);
		RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
		return new InputRoute(fixture, port, controller2, first, second, registries);
	}

	private record InputRoute(Fixture fixture, StorageInputBlockEntity port, BlockPos secondController, ItemStacksResourceHandler first,
			ItemStacksResourceHandler second, RegistryAccess registries) {
	}

	@Test
	void tickDoesNotInitializeUpgradeWrappersDuringInputInvalidation() {
		Fixture fixture = fixture(Blocks.BARREL.defaultBlockState());
		StorageInputBlockEntity port = mock(StorageInputBlockEntity.class);
		when(port.getControllerPos()).thenReturn(Optional.of(ORIGIN.above(3)));
		when(fixture.level().getBlockEntity(ADJACENT, ModBlocks.STORAGE_INPUT_BLOCK_ENTITY_TYPE.get())).thenReturn(Optional.of(port));
		fixture.tick(0);
		UpgradeHandler upgrades = fixture.wrapper().getUpgradeHandler();
		when(upgrades.getSlotWrappers()).thenThrow(new AssertionError("Invalidation must not initialize upgrade wrappers"));
		clearInvocations(fixture.wrapper(), upgrades, fixture.level());

		fixture.invalidate(ADJACENT);

		verify(upgrades).isWrapperActive(fixture.hopper());
		verifyNoMoreInteractions(upgrades);
		verifyNoInteractions(fixture.wrapper(), fixture.level());
	}

	@Test
	void tickPullsFromNewlyAvailableDirectTargetWithoutLosingOrDuplicatingItems() {
		Fixture fixture = fixture(Blocks.BARREL.defaultBlockState());
		ItemStacksResourceHandler source = inventory(11);
		fixture.tick(0);

		fixture.provide(ADJACENT, source);
		fixture.invalidate(ADJACENT);
		fixture.tick(fixture.cooldown());
		fixture.tick(2 * fixture.cooldown());

		assertEquals(3, source.getAmountAsLong(0));
		assertEquals(8, fixture.inventory().getAmountAsLong(0));
	}

	@Test
	void tickRebuildsDoubleChestTargetsWhenOwnerLayoutChanges() {
		ChestBlock chest = ModBlocks.CHEST.get();
		BlockState single = chest.defaultBlockState().setValue(ChestBlock.FACING, SIDE);
		Fixture fixture = fixture(single);
		ResourceHandler<ItemResource> first = handler();
		ResourceHandler<ItemResource> second = handler();
		fixture.provide(ADJACENT, first);
		fixture.tick(0);

		BlockState paired = single.setValue(ChestBlock.TYPE, ChestType.LEFT);
		BlockPos secondPos = ORIGIN.relative(ChestBlock.getConnectedDirection(paired)).relative(SIDE);
		when(fixture.level().getBlockState(ORIGIN)).thenReturn(paired);
		fixture.provide(secondPos, second);
		fixture.tick(fixture.cooldown());
		verify(first, times(2)).size();
		verify(second).size();
		when(fixture.level().getBlockState(ORIGIN)).thenReturn(single);
		fixture.tick(2 * fixture.cooldown());
		verify(first, times(3)).size();
		verify(second, times(1)).size();
	}

	@Test
	void tickObservesMissingCapabilitiesBesideTheSecondChestHalf() {
		BlockState paired = ModBlocks.CHEST.get().defaultBlockState().setValue(ChestBlock.FACING, SIDE).setValue(ChestBlock.TYPE, ChestType.LEFT);
		Fixture fixture = fixture(paired);
		BlockPos secondPos = ORIGIN.relative(ChestBlock.getConnectedDirection(paired)).relative(SIDE);
		ResourceHandler<ItemResource> first = handler();
		ResourceHandler<ItemResource> second = handler();
		fixture.provide(ADJACENT, first);
		fixture.tick(0);

		fixture.provide(secondPos, second);
		fixture.invalidate(secondPos);
		fixture.tick(fixture.cooldown());

		verify(first, times(2)).size();
		verify(second).size();
		verify(fixture.level(), times(2)).getBlockEntity(secondPos, ModBlocks.STORAGE_INPUT_BLOCK_ENTITY_TYPE.get());
	}

	@Test
	void tickRebuildsAfterAdjacentChunkUnloadAndReload() {
		Fixture fixture = fixture(Blocks.BARREL.defaultBlockState());
		ResourceHandler<ItemResource> before = handler();
		ResourceHandler<ItemResource> after = handler();
		fixture.provide(ADJACENT, before);
		fixture.tick(0);

		when(fixture.level().isLoaded(ADJACENT)).thenReturn(false);
		fixture.invalidate(ADJACENT);
		fixture.tick(fixture.cooldown());
		fixture.provide(ADJACENT, after);
		when(fixture.level().isLoaded(ADJACENT)).thenReturn(true);
		fixture.invalidate(ADJACENT);
		fixture.tick(2 * fixture.cooldown());

		verify(before).size();
		verify(after).size();
	}

	@Test
	void tickRequeriesMissingControllerWhenItsChunkLoads() {
		Fixture fixture = fixture(Blocks.BARREL.defaultBlockState());
		BlockPos controller = ORIGIN.above(3);
		StorageInputBlockEntity port = mock(StorageInputBlockEntity.class);
		when(fixture.level().getBlockEntity(ADJACENT, ModBlocks.STORAGE_INPUT_BLOCK_ENTITY_TYPE.get())).thenReturn(Optional.of(port));
		when(port.getControllerPos()).thenReturn(Optional.of(controller));
		when(fixture.level().isLoaded(controller)).thenReturn(false);
		ResourceHandler<ItemResource> handler = handler();
		fixture.provide(controller, handler);
		fixture.tick(0);
		verifyNoInteractions(handler);

		when(fixture.level().isLoaded(controller)).thenReturn(true);
		fixture.invalidate(controller);
		fixture.tick(fixture.cooldown());

		verify(handler).size();
	}

	@Test
	void tickKeepsEntityAutomationDiscoveryLiveWithNegativeBlockCache() {
		Fixture fixture = fixture(Blocks.BARREL.defaultBlockState());
		Entity target = mock(Entity.class);
		ResourceHandler<ItemResource> handler = handler();
		when(target.getCapability(Capabilities.Item.ENTITY_AUTOMATION, SIDE.getOpposite())).thenReturn(handler);
		fixture.tick(0);
		when(fixture.level().getEntities(isNull(Entity.class), any(AABB.class), any())).thenReturn(List.of(target));

		fixture.tick(fixture.cooldown());

		verify(handler).size();
		verify(fixture.level(), times(2)).getEntities(isNull(Entity.class), any(AABB.class), any());
		verify(fixture.level()).getCapability(Capabilities.Item.BLOCK, ADJACENT, SIDE.getOpposite());
	}

	@Test
	void tickDoesNotReuseStationaryRoutingForMovingStorage() {
		Fixture fixture = fixture(Blocks.BARREL.defaultBlockState());
		ResourceHandler<ItemResource> first = handler();
		ResourceHandler<ItemResource> second = handler();
		Entity moving = mock(Entity.class);
		fixture.provide(ADJACENT, first);
		fixture.tick(0);
		fixture.provide(ADJACENT, second);

		when(fixture.level().getGameTime()).thenReturn(fixture.cooldown());
		fixture.hopper().tick(moving, fixture.level(), ORIGIN);
		when(fixture.level().getGameTime()).thenReturn(2 * fixture.cooldown());
		fixture.hopper().tick(moving, fixture.level(), ORIGIN);

		verify(first).size();
		verify(second, times(2)).size();
		verify(fixture.level(), times(3)).getBlockEntity(ADJACENT, ModBlocks.STORAGE_INPUT_BLOCK_ENTITY_TYPE.get());
		verify(fixture.level(), times(3)).getCapability(Capabilities.Item.BLOCK, ADJACENT, SIDE.getOpposite());
	}

	@Test
	void tickRetiresCapabilityListenersWhenUpgradeIsRemoved() {
		Fixture fixture = fixture(Blocks.BARREL.defaultBlockState());
		fixture.tick(0);
		when(fixture.wrapper().getUpgradeHandler().isWrapperActive(fixture.hopper())).thenReturn(false);
		ICapabilityInvalidationListener listener = fixture.listeners().get(ADJACENT).getFirst();
		clearInvocations(fixture.level());

		assertFalse(listener.onInvalidate());

		verifyNoInteractions(fixture.level());
	}

	private static ItemStacksResourceHandler inventory(int count) {
		ItemStacksResourceHandler inventory = new ItemStacksResourceHandler(1);
		if (count > 0) {
			inventory.set(0, resource(), count);
		}
		return inventory;
	}

	private static ItemResource resource() {
		ItemStack stack = new ItemStack(Holder.direct(Items.DIAMOND, DataComponentMap.EMPTY));
		stack.set(DataComponents.MAX_STACK_SIZE, 64);
		return ItemResource.of(stack);
	}

	@SuppressWarnings("unchecked")
	private static ResourceHandler<ItemResource> handler() {
		return mock(ResourceHandler.class);
	}

	private static Fixture fixture(BlockState originalState) {
		HopperUpgradeItem item = mock(HopperUpgradeItem.class);
		when(item.getTransferSpeedTicks()).thenReturn(8L);
		when(item.getMaxTransferStackSize()).thenReturn(4);
		ItemStack upgrade = spy(new ItemStack(ModItems.HOPPER_UPGRADE.get()));
		doReturn(item).when(upgrade).getItem();
		upgrade.set(ModDataComponents.PULL_DIRECTIONS, Set.of(SIDE));
		upgrade.set(ModDataComponents.PUSH_DIRECTIONS, Set.of());
		IStorageWrapper wrapper = mock(IStorageWrapper.class);
		ItemStacksResourceHandler inventory = inventory(0);
		when(wrapper.getInventoryForUpgradeProcessing()).thenReturn(mock(ITrackedContentsItemResourceHandler.class, delegatesTo(inventory)));
		when(wrapper.getSettingsHandler()).thenReturn(mock(SettingsHandler.class));
		UpgradeHandler upgrades = mock(UpgradeHandler.class);
		when(wrapper.getUpgradeHandler()).thenReturn(upgrades);
		HopperUpgradeWrapper hopper = HopperUpgradeItem.TYPE.create(wrapper, upgrade, ignored -> {
		});
		when(upgrades.getSlotWrappers()).thenReturn(Map.of(0, hopper));
		when(upgrades.isWrapperActive(hopper)).thenReturn(true);
		ServerLevel level = mock(ServerLevel.class);
		when(level.isLoaded(any(BlockPos.class))).thenReturn(true);
		when(level.getBlockState(ORIGIN)).thenReturn(originalState);
		Map<BlockPos, List<ICapabilityInvalidationListener>> listeners = new HashMap<>();
		doAnswer(invocation -> {
			listeners.computeIfAbsent(invocation.getArgument(0), ignored -> new ArrayList<>()).add(invocation.getArgument(1));
			return null;
		}).when(level).registerCapabilityListener(any(BlockPos.class), any());
		return new Fixture(level, hopper, item.getTransferSpeedTicks(), wrapper, inventory, listeners);
	}

	private record Fixture(ServerLevel level, HopperUpgradeWrapper hopper, long cooldown, IStorageWrapper wrapper, ItemStacksResourceHandler inventory,
			Map<BlockPos, List<ICapabilityInvalidationListener>> listeners) {
		void provide(BlockPos pos, @Nullable ResourceHandler<ItemResource> resourceHandler) {
			when(level.getCapability(Capabilities.Item.BLOCK, pos, SIDE.getOpposite())).thenReturn(resourceHandler);
		}

		void tick(long time) {
			when(level.getGameTime()).thenReturn(time);
			hopper.tick(null, level, ORIGIN);
		}

		void invalidate(BlockPos pos) {
			List<ICapabilityInvalidationListener> registered = listeners.get(pos);
			assertNotNull(registered, "The physical or routed position must be observed before invalidation");
			registered.removeIf(listener -> !listener.onInvalidate());
		}
	}
}
