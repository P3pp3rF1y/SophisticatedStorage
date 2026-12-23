package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.ICapabilityInvalidationListener;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageSavedData;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointRole;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageGroupManager;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageGroupsSavedData;
import net.p3pp3rf1y.sophisticatedcore.util.RegistryHelper;
import net.p3pp3rf1y.sophisticatedstorage.entity.StorageHolderBase;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import net.p3pp3rf1y.sophisticatedstorage.item.TankBlockItem;
import net.p3pp3rf1y.sophisticatedstorage.settings.FluidMemorySettingsCategory;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

import javax.annotation.Nullable;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static java.util.Objects.requireNonNull;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class MovingTankContentsTest {
	private MockedStatic<RegistryHelper> registryMock;

	@BeforeAll
	static void bootstrap() throws ReflectiveOperationException {
		StorageLinkedCapabilitiesTest.bootstrapMinecraft();
		Constructor<RegisterCapabilitiesEvent> event = RegisterCapabilitiesEvent.class.getDeclaredConstructor();
		event.setAccessible(true);
		Method registerCapabilities = ModBlocks.class.getDeclaredMethod("registerCapabilities", RegisterCapabilitiesEvent.class);
		registerCapabilities.setAccessible(true);
		registerCapabilities.invoke(null, event.newInstance());
	}

	@AfterAll
	static void clearConfig() {
		StorageLinkedCapabilitiesTest.clearConfig();
	}

	@BeforeEach
	void mockRegistryAccess() {
		RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
		registryMock = mockStatic(RegistryHelper.class, CALLS_REAL_METHODS);
		registryMock.when(RegistryHelper::getRegistryAccess).thenReturn(Optional.of(registries));
	}

	@AfterEach
	void closeRegistryMock() {
		registryMock.close();
	}

	@Test
	void fillRejectsDifferentComponentsOnMountedSnapshot() {
		FluidStack remembered = namedWater("Mounted fluid");
		ItemStack assembled = snapshotWithEmptyLock(remembered);
		TankItemStorageWrapper mounted = new TankItemStorageWrapper(assembled);
		IFluidHandler fluid = mounted.getFluidAccess(() -> assembled.getOrDefault(ModDataComponents.LOCKED, false), false);

		int accepted = fluid.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(0, accepted);
		assertTrue(fluid.getFluidInTank(0).isEmpty());
	}

	@Test
	void fillAcceptsRememberedComponentsOnMountedSnapshot() {
		FluidStack remembered = namedWater("Mounted fluid");
		ItemStack assembled = snapshotWithEmptyLock(remembered);
		TankItemStorageWrapper mounted = new TankItemStorageWrapper(assembled);
		IFluidHandler fluid = mounted.getFluidAccess(() -> assembled.getOrDefault(ModDataComponents.LOCKED, false), false);

		int accepted = fluid.fill(remembered, FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertTrue(FluidStack.matches(remembered, fluid.getFluidInTank(0)));
	}

	@Test
	void restoreMovingStackRestoresAnEmptyLockAndItsExactMemory() {
		FluidStack remembered = namedWater("Mounted fluid");
		ItemStack fragment = disassembledEmptyLock(remembered);
		TankBlockEntity restored = emptyPlacedTank();

		restored.restoreMovingStack(fragment);

		assertTrue(restored.isLocked());
		assertTrue(restored.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).isEmpty());
		assertTrue(restored.getStorageWrapper().getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class).getRemembered()
				.isSameFluidSameComponents(remembered));
	}

	@Test
	void setLevelDoesNotSeedOrPublishLegacyMemoryBeforeOnLoad() {
		FluidStack water = namedWater("Placed legacy water");
		ServerLevel level = serverWithRegistries();
		TankBlockEntity restored = unattachedLegacyTank(water);

		restored.setLevel(level);

		verify(level, never()).sendBlockUpdated(any(), any(), any(), anyInt());
		assertFalse(restored.getStorageWrapper().getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class).isInitialized());
	}

	@Test
	void setLevelKeepsTheCapabilityReadyWhenCalledAgainWithTheSameLevel() {
		FluidStack water = namedWater("Placed legacy water");
		ServerLevel level = serverWithRegistries();
		TankBlockEntity restored = unattachedLegacyTank(water);
		restored.setLevel(level);
		restored.onLoad();
		IFluidHandler retained = requireNonNull(restored.getExternalFluidHandler(Direction.NORTH));
		clearInvocations(level);

		restored.setLevel(level);

		verify(level, never()).sendBlockUpdated(any(), any(), any(), anyInt());
		assertTrue(FluidStack.matches(water, retained.getFluidInTank(0)));
	}

	@Test
	void setLevelClosesTheCapabilityWhenAttachedToAnotherLevel() {
		TankBlockEntity restored = unattachedLegacyTank(namedWater("Placed legacy water"));
		restored.setLevel(serverWithRegistries());
		restored.onLoad();
		IFluidHandler retained = requireNonNull(restored.getExternalFluidHandler(Direction.NORTH));
		ServerLevel destination = serverWithRegistries();

		restored.setLevel(destination);

		assertNull(restored.getExternalFluidHandler(Direction.NORTH));
		assertEquals(0, retained.getTanks());
	}

	@Test
	void onChunkUnloadedClosesARetainedCapability() {
		FluidStack water = namedWater("Placed legacy water");
		ServerLevel level = serverWithRegistries();
		TankBlockEntity restored = unattachedLegacyTank(water);
		restored.setLevel(level);
		restored.onLoad();
		IFluidHandler retained = requireNonNull(restored.getExternalFluidHandler(Direction.NORTH));

		restored.onChunkUnloaded();

		assertNull(restored.getExternalFluidHandler(Direction.NORTH));
		assertEquals(0, retained.getTanks());
		assertTrue(retained.drain(water.getAmount(), FluidAction.EXECUTE).isEmpty());
	}

	@ParameterizedTest
	@ValueSource(ints = {0, 1})
	void onLoadRefreshesTheUpperCapabilityCacheWhenBothSegmentsAreReady(int first) {
		FluidStack water = namedWater("Placed legacy water");
		ServerLevel level = serverWithRegistries();
		TankBlockEntity bottom = unattachedLegacyTank(water);
		BlockState state = bottom.getBlockState();
		BlockPos upperPos = BlockPos.ZERO.above();
		TankBlockEntity upper = new TankBlockEntity(upperPos, state);
		bottom.setLevel(level);
		upper.setLevel(level);
		when(level.getBlockEntity(BlockPos.ZERO)).thenReturn(bottom);
		when(level.getBlockEntity(upperPos)).thenReturn(upper);
		when(level.hasChunkAt(BlockPos.ZERO)).thenReturn(true);
		when(level.isLoaded(upperPos)).thenReturn(true);
		bottom.configureGroup(2);
		BlockCapabilityCache<IFluidHandler, Direction> cache = upperCapabilityCache(level, upperPos, state);
		List<TankBlockEntity> segments = List.of(bottom, upper);

		IFluidHandler beforeLoad = cache.getCapability();
		segments.get(first).onLoad();
		IFluidHandler afterFirstLoad = cache.getCapability();
		segments.get(1 - first).onLoad();
		IFluidHandler ready = requireNonNull(cache.getCapability());
		FluidStack stored = ready.getFluidInTank(0).copy();
		FluidStack drained = ready.drain(water.getAmount(), FluidAction.EXECUTE);

		assertNull(beforeLoad);
		assertNull(afterFirstLoad);
		assertTrue(FluidStack.matches(water, stored));
		assertTrue(FluidStack.matches(water, drained));
		assertTrue(FluidStack.matches(water.copyWithAmount(1), rememberedFluid(bottom)));
		assertTrue(ready.isFluidValid(0, water));
		assertFalse(ready.isFluidValid(0, namedWater("Different components")));
	}

	private static BlockCapabilityCache<IFluidHandler, Direction> upperCapabilityCache(ServerLevel level, BlockPos pos, BlockState state) {
		when(level.getBlockState(pos)).thenReturn(state);
		when(level.getCapability(Capabilities.FluidHandler.BLOCK, pos, Direction.NORTH))
				.thenAnswer(invocation -> Capabilities.FluidHandler.BLOCK.getCapability(level, pos, null, null, Direction.NORTH));
		BlockCapabilityCache<IFluidHandler, Direction> cache = BlockCapabilityCache.create(Capabilities.FluidHandler.BLOCK, level, pos, Direction.NORTH);
		ArgumentCaptor<ICapabilityInvalidationListener> listener = ArgumentCaptor.captor();
		verify(level).registerCapabilityListener(eq(pos), listener.capture());
		doAnswer(invocation -> {
			listener.getValue().onInvalidate();
			return null;
		}).when(level).invalidateCapabilities(pos);
		return cache;
	}

	private static TankBlockEntity unattachedLegacyTank(FluidStack water) {
		RegistryAccess registries = RegistryHelper.getRegistryAccess().orElseThrow();
		TankBlockEntity tank = new TankBlockEntity(BlockPos.ZERO, ModBlocks.IRON_TANK.get().defaultBlockState());
		tank.loadAdditional(savedLegacyLock(water, registries), registries);
		return tank;
	}

	private static CompoundTag savedLegacyLock(FluidStack water, RegistryAccess registries) {
		CompoundTag saved = new CompoundTag();
		saved.putBoolean("locked", true);
		saved.put("tankContents", TankItemContents.read(tankWith(water), registries));
		return saved;
	}

	private static ServerLevel serverWithRegistries() {
		RegistryAccess registries = RegistryHelper.getRegistryAccess().orElseThrow();
		ServerLevel level = mock(ServerLevel.class);
		when(level.registryAccess()).thenReturn(registries);
		return level;
	}

	@Test
	void onLoadKeepsTheCapabilityClosedThroughControllerRegistrationAndMemorySync() {
		FluidStack water = namedWater("Placed legacy water");
		ServerLevel level = serverWithRegistries();
		TankBlockEntity restored = unattachedLegacyTank(water);
		restored.setLevel(level);
		BlockPos controllerPos = BlockPos.ZERO.east();
		restored.setControllerPos(controllerPos);
		ServerChunkCache chunks = mock(ServerChunkCache.class);
		LevelChunk chunk = mock(LevelChunk.class);
		ControllerBlockEntity controller = mock(ControllerBlockEntity.class);
		when(level.getChunkSource()).thenReturn(chunks);
		when(level.isInWorldBounds(controllerPos)).thenReturn(true);
		when(chunks.getChunkNow(0, 0)).thenReturn(chunk);
		when(chunk.getBlockEntity(controllerPos, LevelChunk.EntityCreationType.IMMEDIATE)).thenReturn(controller);
		when(controller.isStorageConnected(BlockPos.ZERO)).thenReturn(true);
		when(level.getBlockEntity(BlockPos.ZERO)).thenReturn(restored);
		BlockState state = restored.getBlockState();
		when(level.getBlockState(BlockPos.ZERO)).thenReturn(state);
		List<IFluidHandler> duringLoad = new ArrayList<>();
		doAnswer(invocation -> {
			duringLoad.add(Capabilities.FluidHandler.BLOCK.getCapability(level, BlockPos.ZERO, null, null, Direction.NORTH));
			return null;
		}).when(controller).addStorageStacksAndRegisterListeners(BlockPos.ZERO);
		doAnswer(invocation -> {
			duringLoad.add(Capabilities.FluidHandler.BLOCK.getCapability(level, BlockPos.ZERO, null, null, Direction.NORTH));
			return null;
		}).when(level).sendBlockUpdated(eq(BlockPos.ZERO), any(), any(), anyInt());

		restored.onLoad();

		verify(controller).addStorageStacksAndRegisterListeners(BlockPos.ZERO);
		verify(level).sendBlockUpdated(eq(BlockPos.ZERO), any(), any(), anyInt());
		assertEquals(2, duringLoad.size());
		assertNull(duringLoad.get(0));
		assertNull(duringLoad.get(1));
		IFluidHandler ready = requireNonNull(Capabilities.FluidHandler.BLOCK.getCapability(level, BlockPos.ZERO, null, null, Direction.NORTH));
		assertTrue(FluidStack.matches(water, ready.getFluidInTank(0)));
		assertTrue(FluidStack.matches(water.copyWithAmount(1), rememberedFluid(restored)));
	}

	@Test
	void placeBlockRoutesTheUpperTankBeforePublishingTheNewGroup() throws ReflectiveOperationException {
		FluidStack water = namedWater("Placed packed water");
		ItemStack legacy = tankWith(water);
		legacy.set(ModDataComponents.LOCKED, true);
		legacy.set(ModDataComponents.PACKED, true);
		legacy.set(ModDataComponents.TANK_HEIGHT, 2);
		ServerLevel level = mock(ServerLevel.class);
		TankBlockEntity bottom = emptyPlacedTank(level);
		BlockState state = bottom.getBlockState();
		BlockPos upperPos = BlockPos.ZERO.above();
		TankBlockEntity upper = new TankBlockEntity(upperPos, state);
		upper.setLevel(level);
		when(level.getBlockEntity(upperPos)).thenReturn(upper);
		BlockPlaceContext context = stackedPlacementContext(level, state, legacy);
		List<UpperTankState> notifications = new ArrayList<>();
		doAnswer(invocation -> {
			FluidStack fluid = upper.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).copy();
			notifications.add(new UpperTankState(upper.getPrimary(), upper.isPacked(), new TankState(upper.isLocked(), fluid, rememberedFluid(upper)),
					upper.getExternalFluidHandler(Direction.NORTH)));
			return true;
		}).when(level).setBlock(BlockPos.ZERO, state.setValue(TankBlock.FORM, TankForm.BOTTOM), Block.UPDATE_CLIENTS);
		Method placeBlock = TankBlockItem.class.getDeclaredMethod("placeBlock", BlockPlaceContext.class, BlockState.class);
		placeBlock.setAccessible(true);

		boolean placed = (boolean) placeBlock.invoke(legacy.getItem(), context, state);

		assertTrue(placed);
		assertEquals(1, notifications.size());
		UpperTankState observed = notifications.getFirst();
		assertSame(bottom, observed.primary().orElseThrow());
		assertFalse(observed.packed());
		assertNull(observed.capability());
		assertTrue(observed.storage().locked());
		assertTrue(FluidStack.matches(water, observed.storage().fluid()));
		assertTrue(FluidStack.matches(water.copyWithAmount(1), observed.storage().remembered()));
	}

	private record UpperTankState(Optional<TankBlockEntity> primary, boolean packed, TankState storage, @Nullable IFluidHandler capability) {
	}

	private static BlockPlaceContext stackedPlacementContext(ServerLevel level, BlockState state, ItemStack stack) {
		when(level.hasChunkAt(BlockPos.ZERO)).thenReturn(true);
		BlockPlaceContext context = mock(BlockPlaceContext.class);
		when(context.getLevel()).thenReturn(level);
		when(context.getClickedPos()).thenReturn(BlockPos.ZERO);
		when(context.getItemInHand()).thenReturn(stack);
		when(context.isSecondaryUseActive()).thenReturn(true);
		when(level.isInWorldBounds(any(BlockPos.class))).thenReturn(true);
		when(level.getBlockState(any(BlockPos.class))).thenReturn(Blocks.AIR.defaultBlockState());
		when(level.isUnobstructed(eq(state), any(BlockPos.class), any(CollisionContext.class))).thenReturn(true);
		return context;
	}

	@Test
	void loadAdditionalInstallsTheReplacementLockAndMemoryBeforeNotifyingTheLevel() {
		FluidStack water = namedWater("Replacement legacy water");
		RegistryAccess registries = RegistryHelper.getRegistryAccess().orElseThrow();
		CompoundTag saved = savedLegacyLock(water, registries);
		ServerLevel level = mock(ServerLevel.class);
		TankBlockEntity restored = emptyPlacedTank(level);
		List<TankState> notifications = observeBlockUpdates(level, restored);

		restored.loadAdditional(saved, registries);

		assertEquals(1, notifications.size());
		TankState observed = notifications.getFirst();
		assertTrue(observed.locked());
		assertTrue(FluidStack.matches(water, observed.fluid()));
		assertTrue(FluidStack.matches(water.copyWithAmount(1), observed.remembered()));
	}

	@Test
	void restoreMovingStackPreparesTheLockBeforeNotifyingTheLevel() {
		FluidStack water = namedWater("Restored legacy water");
		ItemStack legacy = tankWith(water);
		legacy.set(ModDataComponents.LOCKED, true);
		ServerLevel level = mock(ServerLevel.class);
		TankBlockEntity restored = emptyPlacedTank(level);
		List<TankState> notifications = observeBlockUpdates(level, restored);

		restored.restoreMovingStack(legacy);

		assertFalse(notifications.isEmpty());
		for (TankState observed : notifications) {
			assertTrue(observed.locked());
			assertTrue(FluidStack.matches(water, observed.fluid()));
			assertTrue(FluidStack.matches(water.copyWithAmount(1), observed.remembered()));
		}
	}

	private static List<TankState> observeBlockUpdates(ServerLevel level, TankBlockEntity tank) {
		List<TankState> notifications = new ArrayList<>();
		doAnswer(invocation -> {
			FluidStack fluid = tank.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).copy();
			notifications.add(new TankState(tank.isLocked(), fluid, rememberedFluid(tank)));
			return null;
		}).when(level).sendBlockUpdated(any(), any(), any(), anyInt());
		return notifications;
	}

	private static FluidStack rememberedFluid(TankBlockEntity tank) {
		return tank.getStorageWrapper().getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class).getRemembered().copy();
	}

	private record TankState(boolean locked, FluidStack fluid, FluidStack remembered) {
	}

	@Test
	void fillRejectsDifferentComponentsAfterRestoringAnEmptyMovingLock() {
		ItemStack fragment = disassembledEmptyLock(namedWater("Mounted fluid"));
		TankBlockEntity restored = emptyPlacedTank();
		restored.restoreMovingStack(fragment);
		IFluidHandler fluid = restored.getStorageWrapper().getFluidAccess(restored::isLocked, false);

		int accepted = fluid.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(0, accepted);
		assertTrue(fluid.getFluidInTank(0).isEmpty());
	}

	@Test
	void fillAcceptsRememberedComponentsAfterRestoringAnEmptyMovingLock() {
		FluidStack remembered = namedWater("Mounted fluid");
		ItemStack fragment = disassembledEmptyLock(remembered);
		TankBlockEntity restored = emptyPlacedTank();
		restored.restoreMovingStack(fragment);
		IFluidHandler fluid = restored.getStorageWrapper().getFluidAccess(restored::isLocked, false);

		int accepted = fluid.fill(remembered, FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertTrue(FluidStack.matches(remembered, fluid.getFluidInTank(0)));
	}

	private static ItemStack disassembledEmptyLock(FluidStack remembered) {
		ItemStack assembled = snapshotWithEmptyLock(remembered);
		TankItemStorageWrapper mounted = new TankItemStorageWrapper(assembled);
		ItemStack snapshot = MovingTankContents.snapshotContents(assembled.copy(), mounted, RegistryHelper.getRegistryAccess().orElseThrow());
		return MovingTankContents.slice(snapshot, 0, 1);
	}

	private static ItemStack snapshotWithEmptyLock(FluidStack remembered) {
		TankBlockEntity source = emptyPlacedTank(mock(ServerLevel.class));
		IFluidHandler fluid = source.getLiveFluidAccess(false).orElseThrow();
		fluid.fill(remembered, FluidAction.EXECUTE);
		source.toggleLock();
		fluid.drain(1000, FluidAction.EXECUTE);
		return MovingTankContents.snapshot(source, RegistryHelper.getRegistryAccess().orElseThrow());
	}

	private static TankBlockEntity emptyPlacedTank() {
		return emptyPlacedTank(mock(Level.class));
	}

	private static TankBlockEntity emptyPlacedTank(Level level) {
		RegistryAccess registries = RegistryHelper.getRegistryAccess().orElseThrow();
		when(level.registryAccess()).thenReturn(registries);
		BlockState state = ModBlocks.IRON_TANK.get().defaultBlockState();
		TankBlockEntity tank = new TankBlockEntity(BlockPos.ZERO, state);
		tank.setLevel(level);
		when(level.getBlockEntity(BlockPos.ZERO)).thenReturn(tank);
		return tank;
	}

	@Test
	void sliceRetainsBottomUpgradesContainersAndIdentity() {
		ItemStack original = fullUpgradedTank(5);

		ItemStack bottom = MovingTankContents.slice(original, 0, 1);

		assertEquals(64000, amount(bottom));
		assertEquals(original.get(ModDataComponents.TANK_UPGRADES), bottom.get(ModDataComponents.TANK_UPGRADES));
		assertEquals(original.get(ModDataComponents.TANK_CONTAINERS), bottom.get(ModDataComponents.TANK_CONTAINERS));
		assertEquals(original.get(ModCoreDataComponents.STORAGE_UUID), bottom.get(ModCoreDataComponents.STORAGE_UUID));
	}

	@Test
	void sliceClampsAMiddleRunToItsUnupgradedCapacity() {
		ItemStack original = fullUpgradedTank(5);

		ItemStack middle = MovingTankContents.slice(original, 1, 2);

		assertEquals(2, middle.get(ModDataComponents.TANK_HEIGHT));
		assertEquals(64000, amount(middle));
		assertFalse(middle.has(ModDataComponents.TANK_UPGRADES));
		assertFalse(middle.has(ModDataComponents.TANK_CONTAINERS));
		assertNotEquals(original.get(ModCoreDataComponents.STORAGE_UUID), middle.get(ModCoreDataComponents.STORAGE_UUID));
	}

	@Test
	void sliceClampsTheTopRunToItsUnupgradedCapacity() {
		ItemStack original = fullUpgradedTank(5);

		ItemStack top = MovingTankContents.slice(original, 3, 2);

		assertEquals(2, top.get(ModDataComponents.TANK_HEIGHT));
		assertEquals(64000, amount(top));
		assertFalse(top.has(ModDataComponents.TANK_UPGRADES));
		assertFalse(top.has(ModDataComponents.TANK_CONTAINERS));
	}

	@Test
	void sliceLeavesTheSourceComponentsUnchanged() {
		ItemStack original = fullUpgradedTank(5);
		ItemStack unchanged = original.copy();

		MovingTankContents.slice(original, 1, 2);

		assertTrue(ItemStack.isSameItemSameComponents(unchanged, original));
	}

	@Test
	void sliceKeepsTheOriginalBottomAsTheUpgradedSingletonOwner() {
		ItemStack original = fullUpgradedTank(3);

		ItemStack bottom = MovingTankContents.slice(original, 0, 1);

		assertEquals(1, bottom.get(ModDataComponents.TANK_HEIGHT));
		assertEquals(64000, amount(bottom));
		assertEquals(Component.literal("Distinct fluid"), bottom.get(ModCoreDataComponents.FLUID_CONTENTS).copy().get(DataComponents.CUSTOM_NAME));
		assertEquals(original.get(ModDataComponents.TANK_UPGRADES), bottom.get(ModDataComponents.TANK_UPGRADES));
		assertEquals(original.get(ModDataComponents.TANK_CONTAINERS), bottom.get(ModDataComponents.TANK_CONTAINERS));
		assertEquals(original.get(ModCoreDataComponents.STORAGE_UUID), bottom.get(ModCoreDataComponents.STORAGE_UUID));
	}

	@Test
	void sliceMakesTheMiddleSingletonIndependentOfTheOriginalOwner() {
		ItemStack original = fullUpgradedTank(3);

		ItemStack middle = MovingTankContents.slice(original, 1, 1);

		assertEquals(1, middle.get(ModDataComponents.TANK_HEIGHT));
		assertEquals(32000, amount(middle));
		assertEquals(Component.literal("Distinct fluid"), middle.get(ModCoreDataComponents.FLUID_CONTENTS).copy().get(DataComponents.CUSTOM_NAME));
		assertFalse(middle.has(ModDataComponents.TANK_UPGRADES));
		assertFalse(middle.has(ModDataComponents.TANK_CONTAINERS));
		assertNotEquals(original.get(ModCoreDataComponents.STORAGE_UUID), middle.get(ModCoreDataComponents.STORAGE_UUID));
	}

	@Test
	void sliceMakesTheTopSingletonIndependentOfTheOriginalOwner() {
		ItemStack original = fullUpgradedTank(3);

		ItemStack top = MovingTankContents.slice(original, 2, 1);

		assertEquals(1, top.get(ModDataComponents.TANK_HEIGHT));
		assertEquals(32000, amount(top));
		assertEquals(Component.literal("Distinct fluid"), top.get(ModCoreDataComponents.FLUID_CONTENTS).copy().get(DataComponents.CUSTOM_NAME));
		assertFalse(top.has(ModDataComponents.TANK_UPGRADES));
		assertFalse(top.has(ModDataComponents.TANK_CONTAINERS));
	}

	@Test
	void sliceAssignsDifferentIdentitiesToIndependentFragments() {
		ItemStack original = fullUpgradedTank(3);

		ItemStack middle = MovingTankContents.slice(original, 1, 1);
		ItemStack top = MovingTankContents.slice(original, 2, 1);

		assertNotEquals(middle.get(ModCoreDataComponents.STORAGE_UUID), top.get(ModCoreDataComponents.STORAGE_UUID));
	}

	@Test
	void sliceKeepsLowFillInTheBottomSegment() {
		ItemStack original = waterTank(3, 1000);

		ItemStack bottom = MovingTankContents.slice(original, 0, 1);

		assertEquals(1000, amount(bottom));
	}

	@Test
	void sliceLeavesTheUpperRunEmptyWhenFluidOnlyOccupiesTheBottom() {
		ItemStack original = waterTank(3, 1000);

		ItemStack upper = MovingTankContents.slice(original, 1, 2);

		assertEquals(0, amount(upper));
	}

	@Test
	void slicePreservesAllComponentsOfAnIntactMove() {
		ItemStack original = waterTank(3, 1000);

		ItemStack intact = MovingTankContents.slice(original, 0, 3);

		assertTrue(ItemStack.isSameItemSameComponents(original, intact));
		assertNotSame(original, intact);
	}

	@Test
	void sliceRejectsARunOutsideTheColumnWithoutChangingItsSource() {
		ItemStack original = waterTank(3, 1000);
		ItemStack unchanged = original.copy();

		assertThrows(IllegalArgumentException.class, () -> MovingTankContents.slice(original, 2, 2));

		assertTrue(ItemStack.isSameItemSameComponents(unchanged, original));
	}

	@Test
	void slicePreservesIntactOverCapacityContents() {
		ItemStack original = waterTank(3, 106000);

		ItemStack intact = MovingTankContents.slice(original, 0, 3);

		assertTrue(ItemStack.isSameItemSameComponents(original, intact));
		assertEquals(106000, amount(intact));
	}

	@Test
	void sliceClampsTheBottomOfAnOverCapacityColumn() {
		ItemStack original = waterTank(3, 106000);

		ItemStack bottom = MovingTankContents.slice(original, 0, 1);

		assertEquals(32000, amount(bottom));
	}

	@Test
	void sliceClampsTheUpperRunOfAnOverCapacityColumn() {
		ItemStack original = waterTank(3, 106000);

		ItemStack upper = MovingTankContents.slice(original, 1, 2);

		assertEquals(64000, amount(upper));
	}

	@Test
	void fillDoesNotNotifyTheMovingOwnerDuringSimulation() {
		ItemStack stack = tank(1);
		AtomicInteger changes = new AtomicInteger();
		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(stack, changes::incrementAndGet);
		wrapper.getContentsUuid();
		wrapper.getTankFluidHandler();
		int before = changes.get();
		ItemStack unchanged = stack.copy();

		int accepted = wrapper.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), FluidAction.SIMULATE);

		assertEquals(1000, accepted);
		assertEquals(before, changes.get());
		assertTrue(ItemStack.isSameItemSameComponents(unchanged, stack));
	}

	@Test
	void fillNotifiesTheMovingOwnerAndPersistsTheFluidOnExecute() {
		ItemStack stack = tank(1);
		AtomicInteger changes = new AtomicInteger();
		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(stack, changes::incrementAndGet);
		wrapper.getContentsUuid();
		wrapper.getTankFluidHandler();
		int before = changes.get();

		int accepted = wrapper.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
		TankItemStorageWrapper reloaded = new TankItemStorageWrapper(stack.copy());

		assertEquals(1000, accepted);
		assertTrue(changes.get() > before);
		assertEquals(1000, reloaded.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void setStackInSlotNotifiesTheMovingOwnerAndPersistsTheContainerChange() {
		ItemStack stack = tank(1);
		AtomicInteger changes = new AtomicInteger();
		TankItemStorageWrapper wrapper = new TankItemStorageWrapper(stack, changes::incrementAndGet);
		wrapper.getContainerInventory();
		int before = changes.get();

		wrapper.getContainerInventory().setStackInSlot(3, new ItemStack(Items.WATER_BUCKET));
		TankItemStorageWrapper reloaded = new TankItemStorageWrapper(stack.copy());

		assertTrue(changes.get() > before);
		assertEquals(Items.WATER_BUCKET, reloaded.getContainerInventory().getStackInSlot(3).getItem());
	}

	@Test
	void restoreMovingRenderStackReplacesAnOldLinkedBindingWithoutChangingSharedOrSourceContents() {
		TankBlockEntity rendered = renderedTank();
		ItemStack original = fullUpgradedTank(3);
		TankItemStorageWrapper shared = new TankItemStorageWrapper(original);
		LinkedStorageEndpointData endpoint = new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID());
		rendered.getStorageWrapper().setLinkedStorage(shared);
		rendered.getStorageWrapper().setLinkedStorageEndpoint(endpoint, LinkedStorageEndpointRole.PRIMARY);
		ItemStack snapshot = projectedTank(64000);
		snapshot.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, endpoint);
		snapshot.set(ModCoreDataComponents.LINKED_STORAGE_PRIMARY_ENDPOINT, true);
		ItemStack unchanged = snapshot.copy();

		rendered.restoreMovingRenderStack(snapshot, null);

		assertEquals(64000, rendered.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
		assertEquals(64000, rendered.getRenderCapacity());
		assertEquals(1, rendered.getHeight());
		assertTrue(rendered.getStorageWrapper().getLinkedStorageEndpoint().isEmpty());
		assertEquals(192000, shared.getTankFluidHandler().getFluidInTank(0).getAmount());
		assertTrue(ItemStack.isSameItemSameComponents(unchanged, snapshot));
	}

	@Test
	void restoreMovingRenderStackRefreshesAnIncreasedFluidAmount() {
		TankBlockEntity rendered = renderedTank();
		ItemStack previous = projectedTank(1000);
		rendered.restoreMovingRenderStack(previous, null);
		ItemStack snapshot = projectedTank(2000);
		snapshot.set(ModCoreDataComponents.STORAGE_UUID, previous.get(ModCoreDataComponents.STORAGE_UUID));

		rendered.restoreMovingRenderStack(snapshot, null);

		assertEquals(2000, rendered.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
		assertEquals(64000, rendered.getRenderCapacity());
	}

	@ParameterizedTest
	@MethodSource("invalidRenderStacks")
	void restoreMovingRenderStackIgnoresInvalidSnapshotsWithoutChangingExistingState(ItemStack invalid) {
		TankBlockEntity rendered = renderedTank();
		rendered.restoreMovingRenderStack(projectedTank(2000), new BlockPos(0, -1, 0));
		TankItemStorageWrapper shared = new TankItemStorageWrapper(fullUpgradedTank(3));
		LinkedStorageEndpointData endpoint = new LinkedStorageEndpointData(UUID.randomUUID(), UUID.randomUUID());
		rendered.getStorageWrapper().setLinkedStorage(shared);
		rendered.getStorageWrapper().setLinkedStorageEndpoint(endpoint, LinkedStorageEndpointRole.PRIMARY);
		CompoundTag before = new CompoundTag();
		rendered.saveAdditional(before, rendered.getLevel().registryAccess());
		int capacity = rendered.getRenderCapacity();

		assertDoesNotThrow(() -> rendered.restoreMovingRenderStack(invalid, null));

		CompoundTag after = new CompoundTag();
		rendered.saveAdditional(after, rendered.getLevel().registryAccess());
		assertEquals(before, after);
		assertEquals(capacity, rendered.getRenderCapacity());
		assertEquals(Optional.of(endpoint), rendered.getStorageWrapper().getLinkedStorageEndpoint());
		assertEquals(192000, shared.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@ParameterizedTest
	@MethodSource("invalidRenderStacks")
	void getRenderBlockEntityKeepsTheUpdatePendingForAnInvalidSnapshot(ItemStack invalid) {
		TankBlockEntity rendered = renderedTank();
		rendered.restoreMovingRenderStack(projectedTank(1000), null);
		RenderHolder holder = renderHolderAwaitingUpdate(rendered, invalid);

		StorageBlockEntity result = holder.getRenderBlockEntity();

		assertSame(rendered, result);
		assertTrue(holder.isRenderUpdatePending());
		assertEquals(1000, rendered.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void getRenderBlockEntityAppliesAValidSnapshotAfterDeferringTheUpdate() {
		TankBlockEntity rendered = renderedTank();
		rendered.restoreMovingRenderStack(projectedTank(1000), null);
		RenderHolder holder = renderHolderAwaitingUpdate(rendered, ItemStack.EMPTY);
		holder.getRenderBlockEntity();
		doReturn(projectedTank(2000)).when(holder).getSyncedStorageStack();

		StorageBlockEntity result = holder.getRenderBlockEntity();

		assertSame(rendered, result);
		assertFalse(holder.isRenderUpdatePending());
		assertEquals(2000, rendered.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
		assertEquals(ModItems.STACK_UPGRADE_TIER_1.get(), rendered.getStorageWrapper().getUpgradeHandler().getStackInSlot(0).getItem());
		assertEquals(Items.BUCKET, rendered.getStorageWrapper().getContainerInventory().getStackInSlot(1).getItem());
		assertEquals(64000, rendered.getRenderCapacity());
	}

	private static RenderHolder renderHolderAwaitingUpdate(TankBlockEntity rendered, ItemStack snapshot) {
		RenderHolder holder = mock(RenderHolder.class, CALLS_REAL_METHODS);
		doReturn(rendered).when(holder).retrieveRenderBlockEntity();
		doReturn(snapshot).when(holder).getSyncedStorageStack();
		holder.requestRenderUpdate();
		return holder;
	}

	private static Stream<ItemStack> invalidRenderStacks() {
		return Stream.of(ItemStack.EMPTY, new ItemStack(Items.AIR), new ItemStack(ModBlocks.GOLD_TANK_ITEM.get(), 0), new ItemStack(Items.STONE),
				new ItemStack(ModBlocks.CHEST_ITEM.get()));
	}

	public abstract static class RenderHolder extends StorageHolderBase {
		private RenderHolder() {
			super(false);
		}

		@Override
		public abstract StorageBlockEntity retrieveRenderBlockEntity();

		@Override
		public abstract ItemStack getSyncedStorageStack();

		void requestRenderUpdate() {
			updateRenderAttributes = true;
		}

		boolean isRenderUpdatePending() {
			return updateRenderAttributes;
		}
	}

	@Test
	void restoreMovingRenderStackRefreshesADecreasedFluidAmount() {
		TankBlockEntity rendered = renderedTank();
		ItemStack previous = projectedTank(2000);
		rendered.restoreMovingRenderStack(previous, null);
		ItemStack snapshot = projectedTank(1000);
		snapshot.set(ModCoreDataComponents.STORAGE_UUID, previous.get(ModCoreDataComponents.STORAGE_UUID));

		rendered.restoreMovingRenderStack(snapshot, null);

		assertEquals(1000, rendered.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
		assertEquals(64000, rendered.getRenderCapacity());
	}

	@Test
	void restoreMovingRenderStackClearsThePreviousFluidAmount() {
		TankBlockEntity rendered = renderedTank();
		ItemStack previous = projectedTank(1000);
		rendered.restoreMovingRenderStack(previous, null);
		ItemStack snapshot = projectedTank(0);
		snapshot.set(ModCoreDataComponents.STORAGE_UUID, previous.get(ModCoreDataComponents.STORAGE_UUID));

		rendered.restoreMovingRenderStack(snapshot, null);

		assertTrue(rendered.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).isEmpty());
		assertEquals(64000, rendered.getRenderCapacity());
	}

	@Test
	void getFluidAccessRejectsAnEmptyFillThroughALockedPrimaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		IFluidHandler primary = host.getFluidAccess(() -> true, false);

		int accepted = primary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(0, accepted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void fillSimulatesALinkedMovingPlayerTransferWithoutLearning() {
		try (LinkedMovingTanks tanks = new LinkedMovingTanks()) {
			FluidStack water = namedWater("Player's moving water");
			CopyingTankHolder holder = tanks.lockedEndpoint();
			IFluidHandler player = holder.getTankFluidAccess(true);

			int accepted = player.fill(water, FluidAction.SIMULATE);

			assertEquals(1000, accepted);
			assertTrue(tanks.remembered().isEmpty());
			assertTrue(tanks.fluid().getFluidInTank(0).isEmpty());
		}
	}

	@Test
	void fillRejectsALinkedMovingAutomaticTransferWithoutLearning() {
		try (LinkedMovingTanks tanks = new LinkedMovingTanks()) {
			FluidStack water = namedWater("Player's moving water");
			IFluidHandler automatic = tanks.lockedEndpoint().getTankFluidAccess(false);

			int accepted = automatic.fill(water, FluidAction.EXECUTE);

			assertEquals(0, accepted);
			assertTrue(tanks.remembered().isEmpty());
			assertTrue(tanks.fluid().getFluidInTank(0).isEmpty());
		}
	}

	@Test
	void fillLearnsExactComponentsFromALinkedMovingPlayerTransfer() {
		try (LinkedMovingTanks tanks = new LinkedMovingTanks()) {
			FluidStack water = namedWater("Player's moving water");
			IFluidHandler player = tanks.lockedEndpoint().getTankFluidAccess(true);

			int accepted = player.fill(water, FluidAction.EXECUTE);

			assertEquals(1000, accepted);
			assertTrue(FluidStack.matches(water, tanks.fluid().getFluidInTank(0)));
			assertTrue(tanks.remembered().isSameFluidSameComponents(water));
		}
	}

	@Test
	void drainEmptiesALinkedMovingTankWithoutForgettingTheLearnedFluid() {
		try (LinkedMovingTanks tanks = new LinkedMovingTanks()) {
			FluidStack water = namedWater("Player's moving water");
			CopyingTankHolder holder = tanks.lockedEndpoint();
			holder.getTankFluidAccess(true).fill(water, FluidAction.EXECUTE);
			IFluidHandler automatic = holder.getTankFluidAccess(false);

			FluidStack drained = automatic.drain(1000, FluidAction.EXECUTE);

			assertTrue(FluidStack.matches(water, drained));
			assertTrue(tanks.fluid().getFluidInTank(0).isEmpty());
			assertTrue(tanks.remembered().isSameFluidSameComponents(water));
		}
	}

	@Test
	void fillRejectsDifferentComponentsAfterDrainingALinkedMovingTank() {
		try (LinkedMovingTanks tanks = new LinkedMovingTanks()) {
			FluidStack water = namedWater("Player's moving water");
			IFluidHandler automatic = drainedPlayerTransfer(tanks, water);

			int accepted = automatic.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

			assertEquals(0, accepted);
			assertTrue(tanks.fluid().getFluidInTank(0).isEmpty());
		}
	}

	@Test
	void fillAcceptsLearnedComponentsAfterDrainingALinkedMovingTank() {
		try (LinkedMovingTanks tanks = new LinkedMovingTanks()) {
			FluidStack water = namedWater("Player's moving water");
			IFluidHandler automatic = drainedPlayerTransfer(tanks, water);

			int accepted = automatic.fill(water, FluidAction.EXECUTE);

			assertEquals(1000, accepted);
			assertTrue(FluidStack.matches(water, tanks.fluid().getFluidInTank(0)));
		}
	}

	private static IFluidHandler drainedPlayerTransfer(LinkedMovingTanks tanks, FluidStack water) {
		CopyingTankHolder holder = tanks.lockedEndpoint();
		holder.getTankFluidAccess(true).fill(water, FluidAction.EXECUTE);
		IFluidHandler automatic = holder.getTankFluidAccess(false);
		automatic.drain(1000, FluidAction.EXECUTE);
		return automatic;
	}

	@Test
	void setStorageItemSeedsLegacyMemoryOnTheCopiedStackBeforeTheFirstDrain() {
		FluidStack water = namedWater("Legacy moving water");
		ItemStack legacy = tankWith(water);
		legacy.set(ModDataComponents.LOCKED, true);
		CopyingTankHolder holder = new CopyingTankHolder(tank(1));

		holder.setStorageItem(legacy);

		assertFalse(legacy.has(ModDataComponents.TANK_FLUID_MEMORY));
		assertTrue(FluidStack.matches(water.copyWithAmount(1), itemMemory(holder).copy()));
		assertTrue(FluidStack.matches(water, holder.getTankFluidAccess(false).drain(1000, FluidAction.EXECUTE)));
		assertTrue(FluidStack.matches(water.copyWithAmount(1), itemMemory(holder).copy()));
	}

	@Test
	void setStorageItemRecordsExplicitEmptyMemoryForAnEmptyLegacyLock() {
		ItemStack legacy = tank(1);
		legacy.set(ModDataComponents.LOCKED, true);
		CopyingTankHolder holder = new CopyingTankHolder(tank(1));

		holder.setStorageItem(legacy);

		assertTrue(holder.getSyncedStorageStack().has(ModDataComponents.TANK_FLUID_MEMORY));
		assertTrue(itemMemory(holder).isEmpty());
	}

	@Test
	void setStorageItemPreservesExplicitEmptyMemoryOnAFilledLockedTank() {
		ItemStack saved = tankWith(namedWater("Moving water"));
		saved.set(ModDataComponents.LOCKED, true);
		saved.set(ModDataComponents.TANK_FLUID_MEMORY, SimpleFluidContent.EMPTY);
		CopyingTankHolder holder = new CopyingTankHolder(tank(1));

		holder.setStorageItem(saved);

		assertTrue(holder.getSyncedStorageStack().has(ModDataComponents.TANK_FLUID_MEMORY));
		assertTrue(itemMemory(holder).isEmpty());
	}

	@Test
	void setStorageItemDoesNotSeedAnUnlockedTank() {
		CopyingTankHolder holder = new CopyingTankHolder(tank(1));
		ItemStack unlocked = tankWith(namedWater("Moving water"));

		holder.setStorageItem(unlocked);

		assertFalse(holder.getSyncedStorageStack().has(ModDataComponents.TANK_FLUID_MEMORY));
	}

	@Test
	void setStorageItemDoesNotSeedLegacyMemoryOnTheClient() {
		ItemStack legacy = tankWith(namedWater("Client water"));
		legacy.set(ModDataComponents.LOCKED, true);
		CopyingTankHolder holder = new CopyingTankHolder(tank(1), mock(ClientLevel.class));

		holder.setStorageItem(legacy);

		assertFalse(holder.getSyncedStorageStack().has(ModDataComponents.TANK_FLUID_MEMORY));
	}

	@Test
	void setStorageItemDoesNotSeedAnUnresolvedLinkedSnapshot() {
		try (LinkedMovingTanks tanks = new LinkedMovingTanks()) {
			ItemStack legacy = tankWith(namedWater("Snapshot water"));
			legacy.set(ModDataComponents.LOCKED, true);
			legacy.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, new LinkedStorageEndpointData(tanks.group, UUID.randomUUID()));
			CopyingTankHolder holder = new CopyingTankHolder(tank(1), tanks.level);

			holder.setStorageItem(legacy);

			assertFalse(holder.getSyncedStorageStack().has(ModDataComponents.TANK_FLUID_MEMORY));
		}
	}

	@Test
	void attachServerTankStorageSeedsMemoryBeforeFirstAccessAfterLevelArrival() {
		ItemStack legacy = tankWith(namedWater("Late level water"));
		legacy.set(ModDataComponents.LOCKED, true);
		CopyingTankHolder holder = new CopyingTankHolder(legacy, null);
		assertFalse(holder.getSyncedStorageStack().has(ModDataComponents.TANK_FLUID_MEMORY));

		holder.setLevel(mock(ServerLevel.class));

		assertTrue(itemMemory(holder).isSameFluidSameComponents(namedWater("Late level water")));
	}

	@Test
	void toggleLockCapturesExactFluidOnTheCopiedMovingStack() {
		FluidStack water = namedWater("Moving water");
		CopyingTankHolder holder = new CopyingTankHolder(tankWith(water));
		holder.getTankFluidAccess(false);
		holder.setSyncedStorageStack(holder.getSyncedStorageStack());

		holder.toggleLock();

		assertTrue(holder.isLocked());
		assertTrue(itemMemory(holder).isSameFluidSameComponents(water));
	}

	@Test
	void drainThroughARetainedMovingViewPreservesTheCapturedMemory() {
		FluidStack water = namedWater("Moving water");
		CopyingTankHolder holder = new CopyingTankHolder(tankWith(water));
		IFluidHandler retained = holder.getTankFluidAccess(false);
		holder.setSyncedStorageStack(holder.getSyncedStorageStack());
		holder.toggleLock();

		FluidStack drained = retained.drain(1000, FluidAction.EXECUTE);

		assertTrue(FluidStack.matches(water, drained));
		assertTrue(retained.getFluidInTank(0).isEmpty());
		assertTrue(itemMemory(holder).isSameFluidSameComponents(water));
	}

	@Test
	void fillThroughARetainedMovingViewRejectsDifferentComponentsAfterDraining() {
		IFluidHandler retained = drainedLockedMovingTank(namedWater("Moving water")).retainedFluid();

		int accepted = retained.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(0, accepted);
		assertTrue(retained.getFluidInTank(0).isEmpty());
	}

	@Test
	void fillThroughARetainedMovingViewAcceptsCapturedComponentsAfterDraining() {
		FluidStack water = namedWater("Moving water");
		IFluidHandler retained = drainedLockedMovingTank(water).retainedFluid();

		int accepted = retained.fill(water, FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertTrue(FluidStack.matches(water, retained.getFluidInTank(0)));
	}

	@Test
	void toggleLockClearsMemoryOnTheCopiedMovingStack() {
		CopyingTankHolder holder = drainedLockedMovingTank(namedWater("Moving water")).holder();
		holder.setSyncedStorageStack(holder.getSyncedStorageStack());

		holder.toggleLock();

		assertFalse(holder.isLocked());
		assertTrue(itemMemory(holder).isEmpty());
	}

	@Test
	void fillThroughARetainedMovingViewAcceptsNewFluidAfterUnlocking() {
		DrainedLockedMovingTank tank = drainedLockedMovingTank(namedWater("Moving water"));
		CopyingTankHolder holder = tank.holder();
		IFluidHandler retained = tank.retainedFluid();
		holder.setSyncedStorageStack(holder.getSyncedStorageStack());
		holder.toggleLock();

		int accepted = retained.fill(new FluidStack(Fluids.LAVA, 1000), FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertTrue(retained.getFluidInTank(0).is(Fluids.LAVA));
	}

	private static DrainedLockedMovingTank drainedLockedMovingTank(FluidStack water) {
		CopyingTankHolder holder = new CopyingTankHolder(tankWith(water));
		IFluidHandler retained = holder.getTankFluidAccess(false);
		holder.setSyncedStorageStack(holder.getSyncedStorageStack());
		holder.toggleLock();
		retained.drain(1000, FluidAction.EXECUTE);
		return new DrainedLockedMovingTank(holder, retained);
	}

	private record DrainedLockedMovingTank(CopyingTankHolder holder, IFluidHandler retainedFluid) {
	}

	private static SimpleFluidContent itemMemory(CopyingTankHolder holder) {
		return holder.getSyncedStorageStack().getOrDefault(ModDataComponents.TANK_FLUID_MEMORY, SimpleFluidContent.EMPTY);
	}

	private static FluidStack namedWater(String name) {
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		water.set(DataComponents.CUSTOM_NAME, Component.literal(name));
		return water;
	}

	private static ItemStack tankWith(FluidStack fluid) {
		ItemStack stack = tank(1);
		stack.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(fluid));
		return stack;
	}

	@Test
	void toggleLockClearsSharedMemoryWithoutUnlockingTheOtherMovingEndpoint() {
		try (LinkedMovingTanks tanks = new LinkedMovingTanks()) {
			DrainedLinkedPair pair = drainedLinkedPair(tanks, namedWater("Shared moving water"));
			assertFalse(tanks.remembered().isEmpty());

			pair.first().toggleLock();

			assertFalse(pair.first().isLocked());
			assertTrue(pair.second().isLocked());
			assertTrue(tanks.remembered().isEmpty());
		}
	}

	@Test
	void fillAtAnotherLockedMovingEndpointRejectsDifferentComponents() {
		try (LinkedMovingTanks tanks = new LinkedMovingTanks()) {
			DrainedLinkedPair pair = drainedLinkedPair(tanks, namedWater("Shared moving water"));
			IFluidHandler second = pair.second().getTankFluidAccess(false);

			int accepted = second.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

			assertEquals(0, accepted);
			assertTrue(tanks.fluid().getFluidInTank(0).isEmpty());
		}
	}

	@Test
	void fillAtAnotherLockedMovingEndpointAcceptsSharedRememberedComponents() {
		try (LinkedMovingTanks tanks = new LinkedMovingTanks()) {
			FluidStack water = namedWater("Shared moving water");
			DrainedLinkedPair pair = drainedLinkedPair(tanks, water);
			IFluidHandler second = pair.second().getTankFluidAccess(false);

			int accepted = second.fill(water, FluidAction.EXECUTE);

			assertEquals(1000, accepted);
			assertTrue(FluidStack.matches(water, tanks.fluid().getFluidInTank(0)));
		}
	}

	@Test
	void fillAtTheStillLockedMovingEndpointRejectsTheFormerSharedMemory() {
		try (LinkedMovingTanks tanks = new LinkedMovingTanks()) {
			FluidStack water = namedWater("Shared moving water");
			DrainedLinkedPair pair = drainedLinkedPair(tanks, water);
			IFluidHandler second = pair.second().getTankFluidAccess(false);
			pair.first().toggleLock();

			int accepted = second.fill(water, FluidAction.EXECUTE);

			assertEquals(0, accepted);
			assertTrue(tanks.fluid().getFluidInTank(0).isEmpty());
		}
	}

	@Test
	void fillAtTheUnlockedMovingEndpointAcceptsDifferentFluid() {
		try (LinkedMovingTanks tanks = new LinkedMovingTanks()) {
			DrainedLinkedPair pair = drainedLinkedPair(tanks, namedWater("Shared moving water"));
			IFluidHandler first = pair.first().getTankFluidAccess(false);
			pair.first().toggleLock();

			int accepted = first.fill(new FluidStack(Fluids.LAVA, 1000), FluidAction.EXECUTE);

			assertEquals(1000, accepted);
			assertTrue(tanks.fluid().getFluidInTank(0).is(Fluids.LAVA));
		}
	}

	private static DrainedLinkedPair drainedLinkedPair(LinkedMovingTanks tanks, FluidStack water) {
		tanks.fluid().fill(water, FluidAction.EXECUTE);
		CopyingTankHolder first = tanks.lockedEndpoint();
		CopyingTankHolder second = tanks.lockedEndpoint();
		first.getTankFluidAccess(false).drain(1000, FluidAction.EXECUTE);
		return new DrainedLinkedPair(first, second);
	}

	private record DrainedLinkedPair(CopyingTankHolder first, CopyingTankHolder second) {
	}

	private static final class LinkedMovingTanks implements AutoCloseable {
		private final ServerLevel level = mock(ServerLevel.class);
		private final TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		private final UUID group = UUID.randomUUID();
		private final LinkedStorageGroupManager manager = mock(LinkedStorageGroupManager.class);
		private final MockedStatic<LinkedStorageGroupsSavedData> groups;

		private LinkedMovingTanks() {
			LinkedStorageGroupsSavedData authority = mock(LinkedStorageGroupsSavedData.class);
			when(authority.manager()).thenReturn(manager);
			groups = mockStatic(LinkedStorageGroupsSavedData.class);
			groups.when(() -> LinkedStorageGroupsSavedData.get(level)).thenReturn(authority);
		}

		private CopyingTankHolder lockedEndpoint() {
			LinkedStorageEndpointData endpoint = new LinkedStorageEndpointData(group, UUID.randomUUID());
			when(manager.isEndpointMember(group, endpoint.endpointId())).thenReturn(true);
			when(manager.resolveVirtualHost(endpoint, false)).thenReturn(Optional.of(host));
			ItemStack stack = tank(1);
			stack.set(ModCoreDataComponents.LINKED_STORAGE_ENDPOINT, endpoint);
			CopyingTankHolder holder = new CopyingTankHolder(stack, level);
			holder.toggleLock();
			return holder;
		}

		private IFluidHandler fluid() {
			return host.getTankFluidHandler();
		}

		private SimpleFluidContent remembered() {
			return host.getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class).getRemembered();
		}

		@Override
		public void close() {
			groups.close();
		}
	}

	@Test
	void getTankFluidAccessResolvesTheReplacementWhenTheRetainedViewReadsFirst() {
		CopyingTankHolder holder = new CopyingTankHolder(waterTank(1, 1000));
		IFluidHandler retained = holder.getTankFluidAccess(false);
		TankStorageWrapper original = (TankStorageWrapper) holder.getStorageWrapper();
		FluidStack lava = replacementLava();
		ItemStack replacement = tankWith(lava);
		holder.setStorageItem(replacement);

		FluidStack retainedRead = retained.getFluidInTank(0);

		assertNotSame(original, holder.getStorageWrapper());
		assertTrue(FluidStack.matches(lava, retainedRead));
		assertTrue(FluidStack.matches(lava, holder.getTankFluidAccess(false).getFluidInTank(0)));
	}

	@Test
	void getTankFluidAccessResolvesTheReplacementWhenTheFreshViewReadsFirst() {
		CopyingTankHolder holder = new CopyingTankHolder(waterTank(1, 1000));
		IFluidHandler retained = holder.getTankFluidAccess(false);
		TankStorageWrapper original = (TankStorageWrapper) holder.getStorageWrapper();
		FluidStack lava = replacementLava();
		holder.setStorageItem(tankWith(lava));

		IFluidHandler fresh = holder.getTankFluidAccess(false);
		FluidStack freshRead = fresh.getFluidInTank(0);

		assertNotSame(original, holder.getStorageWrapper());
		assertTrue(FluidStack.matches(lava, freshRead));
		assertTrue(FluidStack.matches(lava, retained.getFluidInTank(0)));
	}

	@Test
	void drainThroughARetainedViewMutatesOnlyTheSyncedCopyOfTheReplacement() {
		CopyingTankHolder holder = new CopyingTankHolder(waterTank(1, 1000));
		IFluidHandler retained = holder.getTankFluidAccess(false);
		TankStorageWrapper original = (TankStorageWrapper) holder.getStorageWrapper();
		FluidStack lava = replacementLava();
		ItemStack replacement = tankWith(lava);
		holder.setStorageItem(replacement);
		IFluidHandler fresh = holder.getTankFluidAccess(false);

		FluidStack drained = retained.drain(1000, FluidAction.EXECUTE);

		assertTrue(FluidStack.matches(lava.copyWithAmount(1000), drained));
		assertTrue(FluidStack.matches(drained, fresh.getFluidInTank(0)));
		assertTrue(FluidStack.matches(new FluidStack(Fluids.WATER, 1000), original.getTankFluidHandler().getFluidInTank(0)));
		assertEquals(SimpleFluidContent.copyOf(lava), replacement.get(ModCoreDataComponents.FLUID_CONTENTS));
	}

	private static FluidStack replacementLava() {
		FluidStack lava = new FluidStack(Fluids.LAVA, 2000);
		lava.set(DataComponents.CUSTOM_NAME, Component.literal("Replacement lava"));
		return lava;
	}

	private static final class CopyingTankHolder extends RenderHolder {
		private Level level;
		private ItemStack syncedStack;

		private CopyingTankHolder(ItemStack stack) {
			this(stack, mock(ServerLevel.class));
		}

		private CopyingTankHolder(ItemStack stack, Level level) {
			this.level = level;
			setStorageItem(stack);
		}

		private void setLevel(ServerLevel level) {
			this.level = level;
			attachServerTankStorage(level);
		}

		@Override
		public ItemStack getSyncedStorageStack() {
			return syncedStack;
		}

		@Override
		protected void setSyncedStorageStack(ItemStack stack) {
			syncedStack = stack.copy();
		}

		@Override
		protected boolean isLocked(ItemStack stack) {
			return stack.getOrDefault(ModDataComponents.LOCKED, false);
		}

		@Override
		protected void setLocked(boolean locked) {
			syncedStack.set(ModDataComponents.LOCKED, locked);
		}

		@Override
		protected Level getLevel() {
			return level;
		}

		@Override
		protected boolean isOwnContainer(Player player) {
			throw new UnsupportedOperationException();
		}

		@Override
		protected void playSound(SoundEvent sound) {
			throw new UnsupportedOperationException();
		}

		@Override
		protected Entity getEntity() {
			throw new UnsupportedOperationException();
		}

		@Override
		protected IStorageSavedData getStorageData(UUID storageId) {
			throw new UnsupportedOperationException();
		}

		@Override
		protected Vec3 getPosition() {
			throw new UnsupportedOperationException();
		}

		@Override
		protected CustomPacketPayload createOpennessPayload() {
			throw new UnsupportedOperationException();
		}

		@Override
		public StorageBlockEntity retrieveRenderBlockEntity() {
			throw new UnsupportedOperationException();
		}

		@Override
		protected AABB getPickupBoundingBox() {
			throw new UnsupportedOperationException();
		}

		@Override
		protected void refreshRenderBlockEntity() {
			throw new UnsupportedOperationException();
		}

		@Override
		protected void openMenu(Player player) {
			throw new UnsupportedOperationException();
		}
	}

	@Test
	void getFluidAccessSimulatesAnUnlockedSecondaryFillDespiteALockedPrimaryCarrier() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		IFluidHandler secondary = host.getFluidAccess(() -> false, false);

		int accepted = secondary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.SIMULATE);

		assertEquals(1000, accepted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getFluidAccessAcceptsAnUnlockedSecondaryFillDespiteALockedPrimaryCarrier() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		IFluidHandler secondary = host.getFluidAccess(() -> false, false);

		int accepted = secondary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertEquals(1000, host.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void getFluidAccessObservesASecondaryEndpointBecomingLocked() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		AtomicBoolean locked = new AtomicBoolean(false);
		IFluidHandler secondary = host.getFluidAccess(locked::get, false);
		locked.set(true);

		int accepted = secondary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(0, accepted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getFluidAccessAllowsMatchingFluidThroughALockedSecondaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		host.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
		IFluidHandler secondary = host.getFluidAccess(() -> true, false);

		int accepted = secondary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertEquals(2000, host.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void getFluidAccessRejectsDifferentFluidThroughALockedSecondaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		host.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
		IFluidHandler secondary = host.getFluidAccess(() -> true, false);

		int accepted = secondary.fill(new FluidStack(Fluids.LAVA, 1000), FluidAction.EXECUTE);

		assertEquals(0, accepted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).is(Fluids.WATER));
		assertEquals(1000, host.getTankFluidHandler().getFluidInTank(0).getAmount());
	}

	@Test
	void getFluidAccessAllowsDrainingThroughALockedSecondaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		host.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 2000), FluidAction.EXECUTE);
		IFluidHandler secondary = host.getFluidAccess(() -> true, false);

		FluidStack drained = secondary.drain(2000, FluidAction.EXECUTE);

		assertTrue(drained.is(Fluids.WATER));
		assertEquals(2000, drained.getAmount());
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).isEmpty());
	}

	@Test
	void getFluidAccessAcceptsAnEmptyLockedSecondaryRefillAfterDraining() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		IFluidHandler secondary = host.getFluidAccess(() -> true, false);
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		host.getTankFluidHandler().fill(water, FluidAction.EXECUTE);
		host.updateFluidLock(true);
		secondary.drain(1000, FluidAction.EXECUTE);

		int accepted = secondary.fill(water, FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertTrue(FluidStack.matches(water, host.getTankFluidHandler().getFluidInTank(0)));
	}

	@Test
	void getFluidAccessObservesThePrimaryEndpointBecomingUnlocked() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		AtomicBoolean locked = new AtomicBoolean(true);
		IFluidHandler primary = host.getFluidAccess(locked::get, false);
		locked.set(false);

		int accepted = primary.fill(new FluidStack(Fluids.LAVA, 1000), FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).is(Fluids.LAVA));
	}

	@Test
	void getFluidAccessAllowsNewFluidAfterDrainingAndUnlockingTheSecondaryEndpoint() {
		TankLinkedStorageHostWrapper host = linkedHostWithLockedPrimaryCarrier();
		host.getTankFluidHandler().fill(new FluidStack(Fluids.LAVA, 1000), FluidAction.EXECUTE);
		AtomicBoolean locked = new AtomicBoolean(true);
		IFluidHandler secondary = host.getFluidAccess(locked::get, false);
		secondary.drain(1000, FluidAction.EXECUTE);
		locked.set(false);

		int accepted = secondary.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertTrue(host.getTankFluidHandler().getFluidInTank(0).is(Fluids.WATER));
	}

	private static ItemStack tank(int height) {
		ItemStack stack = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
		stack.set(ModDataComponents.TANK_HEIGHT, height);
		stack.set(ModCoreDataComponents.STORAGE_UUID, UUID.randomUUID());
		stack.set(ModDataComponents.TANK_CONTAINERS, ItemContainerContents.fromItems(List.of(ItemStack.EMPTY, new ItemStack(Items.BUCKET))));
		return stack;
	}

	private static ItemStack upgradedTank(int height) {
		ItemStack stack = tank(height);
		stack.set(ModDataComponents.TANK_UPGRADES, ItemContainerContents.fromItems(List.of(new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()))));
		return stack;
	}

	private static ItemStack fullUpgradedTank(int height) {
		ItemStack stack = upgradedTank(height);
		int capacity = new TankItemStorageWrapper(stack).getCapacity();
		FluidStack fluid = new FluidStack(Fluids.WATER, capacity);
		fluid.set(DataComponents.CUSTOM_NAME, Component.literal("Distinct fluid"));
		stack.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(fluid));
		return stack;
	}

	private static ItemStack waterTank(int height, int amount) {
		ItemStack stack = tank(height);
		stack.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(new FluidStack(Fluids.WATER, amount)));
		return stack;
	}

	private static TankBlockEntity renderedTank() {
		Level level = mock(Level.class);
		when(level.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
		TankBlockEntity rendered = new TankBlockEntity(BlockPos.ZERO, ModBlocks.GOLD_TANK.get().defaultBlockState());
		rendered.setLevel(level);
		return rendered;
	}

	private static ItemStack projectedTank(int amount) {
		ItemStack snapshot = upgradedTank(1);
		snapshot.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(new FluidStack(Fluids.WATER, amount)));
		CompoundTag renderInfo = new CompoundTag();
		renderInfo.put(MovingTankContents.RENDER_TAG, TankItemContents.read(snapshot, RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY)));
		renderInfo.putInt(MovingTankContents.RENDER_CAPACITY_TAG, 64000);
		snapshot.set(ModCoreDataComponents.RENDER_INFO_TAG, CustomData.of(renderInfo));
		return snapshot;
	}

	private static TankLinkedStorageHostWrapper linkedHostWithLockedPrimaryCarrier() {
		ILinkedStorageContents contents = mock(ILinkedStorageContents.class);
		when(contents.contents()).thenReturn(new CompoundTag());
		when(contents.groupId()).thenReturn(UUID.randomUUID());
		return TankLinkedStorageHostWrapper.create(contents, TankLinkedStorageHostWrapper.carrier(TankTier.GOLD, 1, Component.literal("Primary"), true));
	}

	private static int amount(ItemStack stack) {
		return stack.getOrDefault(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.EMPTY).getAmount();
	}
}
