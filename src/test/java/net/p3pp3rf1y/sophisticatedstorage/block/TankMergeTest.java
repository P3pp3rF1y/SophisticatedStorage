package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.util.RegistryHelper;
import net.p3pp3rf1y.sophisticatedstorage.client.gui.StorageTranslationHelper;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import net.p3pp3rf1y.sophisticatedstorage.item.StorageTierUpgradeItem;
import net.p3pp3rf1y.sophisticatedstorage.item.TankBlockItem;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TankMergeTest {
	@BeforeAll
	static void bootstrap() throws ReflectiveOperationException {
		StorageLinkedCapabilitiesTest.bootstrapMinecraft();
	}

	@AfterAll
	static void clearConfig() {
		StorageLinkedCapabilitiesTest.clearConfig();
	}

	@Test
	void extendWithKeepsTheLowerTanksUpgrades() {
		try (MockedStatic<RegistryHelper> registry = registry()) {
			TankBlockEntity primary = group(2);
			FluidStack water = new FluidStack(Fluids.WATER, 10000);
			water.set(DataComponents.CUSTOM_NAME, Component.literal("Matching fluid"));
			primary.getStorageWrapper().getTankFluidHandler().fill(water, IFluidHandler.FluidAction.EXECUTE);
			Optional<UUID> id = primary.getStorageWrapper().getContentsUuid();
			installStackUpgradeAndPump(primary.getStorageWrapper());
			ItemStack placed = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
			TankItemStorageWrapper incoming = new TankItemStorageWrapper(placed);
			incoming.getTankFluidHandler().fill(water.copyWithAmount(20000), IFluidHandler.FluidAction.EXECUTE);
			primary.toggleLock();
			ItemStack originalPayload = placed.copy();

			primary.extendWith(placed);

			assertEquals(3, primary.getHeight());
			assertEquals(192000, primary.getStorageWrapper().getCapacity());
			FluidStack merged = primary.getStorageWrapper().getTankFluidHandler().getFluidInTank(0);
			assertEquals(30000, merged.getAmount());
			assertTrue(FluidStack.isSameFluidSameComponents(water, merged));
			assertTrue(primary.getStorageWrapper().getUpgradeHandler().getStackInSlot(0).isEmpty());
			assertTrue(primary.getStorageWrapper().getUpgradeHandler().getStackInSlot(1).is(ModItems.STACK_UPGRADE_TIER_1));
			assertTrue(primary.getStorageWrapper().getUpgradeHandler().getStackInSlot(2).is(ModItems.PUMP_UPGRADE));
			assertEquals(id, primary.getStorageWrapper().getContentsUuid());
			assertTrue(primary.isLocked());
			assertTrue(ItemStack.isSameItemSameComponents(originalPayload, placed));
		}
	}

	@Test
	void extendWithTransfersTheIncomingTanksUpgrades() {
		try (MockedStatic<RegistryHelper> registry = registry()) {
			TankBlockEntity primary = group(2);
			FluidStack water = new FluidStack(Fluids.WATER, 10000);
			water.set(DataComponents.CUSTOM_NAME, Component.literal("Matching fluid"));
			primary.getStorageWrapper().getTankFluidHandler().fill(water, IFluidHandler.FluidAction.EXECUTE);
			Optional<UUID> id = primary.getStorageWrapper().getContentsUuid();
			ItemStack placed = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
			TankItemStorageWrapper incoming = new TankItemStorageWrapper(placed);
			installStackUpgradeAndPump(incoming);
			incoming.getTankFluidHandler().fill(water.copyWithAmount(40000), IFluidHandler.FluidAction.EXECUTE);
			primary.toggleLock();
			ItemStack originalPayload = placed.copy();

			primary.extendWith(placed);

			assertEquals(3, primary.getHeight());
			assertEquals(192000, primary.getStorageWrapper().getCapacity());
			assertTrue(FluidStack.matches(water.copyWithAmount(50000), primary.getStorageWrapper().getTankFluidHandler().getFluidInTank(0)));
			assertTrue(primary.getStorageWrapper().getUpgradeHandler().getStackInSlot(0).isEmpty());
			assertTrue(primary.getStorageWrapper().getUpgradeHandler().getStackInSlot(1).is(ModItems.STACK_UPGRADE_TIER_1));
			assertTrue(primary.getStorageWrapper().getUpgradeHandler().getStackInSlot(2).is(ModItems.PUMP_UPGRADE));
			assertEquals(id, primary.getStorageWrapper().getContentsUuid());
			assertTrue(primary.isLocked());
			assertTrue(ItemStack.isSameItemSameComponents(originalPayload, placed));
		}
	}

	private static void installStackUpgradeAndPump(TankStorageWrapper wrapper) {
		wrapper.getUpgradeHandler().setStackInSlot(1, new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()));
		wrapper.getUpgradeHandler().setStackInSlot(2, new ItemStack(ModItems.PUMP_UPGRADE.get()));
	}

	@ParameterizedTest
	@ValueSource(ints = {2, 3, 4, 5})
	void tryUpgradeStorageReportsTheWholeColumnsRequiredCountWhenUsingASecondary(int height) {
		try (MockedStatic<RegistryHelper> registry = registry()) {
			TankBlockEntity primary = group(height);
			primary.getStorageWrapper().getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
			ServerLevel level = (ServerLevel) primary.getLevel();
			BlockPos clickedPos = BlockPos.ZERO.above(height - 1);
			ItemStack upgrades = new ItemStack(ModItems.GOLD_TO_DIAMOND_TIER_UPGRADE.get(), height - 1);
			Player player = mock(Player.class);

			InteractionResult result = ((StorageTierUpgradeItem) upgrades.getItem()).tryUpgradeStorage(upgrades, level, clickedPos, primary.getBlockState(),
					player);

			assertEquals(InteractionResult.FAIL, result);
			verify(player).displayClientMessage(
					Component.translatable(StorageTranslationHelper.INSTANCE.translGui("status.too_low_tier_upgrade_count"), height, upgrades.getHoverName()),
					true);
			assertEquals(height - 1, upgrades.getCount());
			assertEquals(TankTier.GOLD, primary.getTier());
			assertEquals(height, primary.getHeight());
			assertEquals(1000, primary.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
		}
	}

	@Test
	void canExtendWithRejectsAnIncomingUpgradeWhenBothTanksHaveUpgrades() {
		try (MockedStatic<RegistryHelper> registry = registry()) {
			TankBlockEntity primary = waterTankWithPump();
			ItemStack placed = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
			TankItemStorageWrapper incoming = new TankItemStorageWrapper(placed);
			incoming.getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()));
			incoming.getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 30000), IFluidHandler.FluidAction.EXECUTE);
			ItemStack originalPayload = placed.copy();

			boolean canExtend = primary.canExtendWith(placed);

			assertFalse(canExtend);
			assertWaterTankWithPumpUnchanged(primary);
			assertTrue(ItemStack.isSameItemSameComponents(originalPayload, placed));
		}
	}

	@Test
	void canExtendWithRejectsIncomingWaterWithDifferentComponents() {
		try (MockedStatic<RegistryHelper> registry = registry()) {
			TankBlockEntity primary = waterTankWithPump();
			ItemStack placed = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
			FluidStack water = new FluidStack(Fluids.WATER, 1000);
			water.set(DataComponents.CUSTOM_NAME, Component.literal("Different components"));
			new TankItemStorageWrapper(placed).getTankFluidHandler().fill(water, IFluidHandler.FluidAction.EXECUTE);
			ItemStack originalPayload = placed.copy();

			boolean canExtend = primary.canExtendWith(placed);

			assertFalse(canExtend);
			assertWaterTankWithPumpUnchanged(primary);
			assertTrue(ItemStack.isSameItemSameComponents(originalPayload, placed));
		}
	}

	@Test
	void canExtendWithRejectsLavaForATankContainingWater() {
		try (MockedStatic<RegistryHelper> registry = registry()) {
			TankBlockEntity primary = waterTankWithPump();
			ItemStack placed = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
			new TankItemStorageWrapper(placed).getTankFluidHandler().fill(new FluidStack(Fluids.LAVA, 1000), IFluidHandler.FluidAction.EXECUTE);
			ItemStack originalPayload = placed.copy();

			boolean canExtend = primary.canExtendWith(placed);

			assertFalse(canExtend);
			assertWaterTankWithPumpUnchanged(primary);
			assertTrue(ItemStack.isSameItemSameComponents(originalPayload, placed));
		}
	}

	@Test
	void canExtendWithAcceptsAnEmptyTankWithoutChangingEitherOwner() {
		try (MockedStatic<RegistryHelper> registry = registry()) {
			TankBlockEntity primary = waterTankWithPump();
			ItemStack placed = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
			placed.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.EMPTY);
			ItemStack originalPayload = placed.copy();

			boolean canExtend = primary.canExtendWith(placed);

			assertTrue(canExtend);
			assertWaterTankWithPumpUnchanged(primary);
			assertTrue(ItemStack.isSameItemSameComponents(originalPayload, placed));
		}
	}

	private static TankBlockEntity waterTankWithPump() {
		TankBlockEntity primary = group(1);
		primary.getStorageWrapper().getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
		primary.getStorageWrapper().getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.PUMP_UPGRADE.get()));
		return primary;
	}

	private static void assertWaterTankWithPumpUnchanged(TankBlockEntity primary) {
		assertEquals(1, primary.getHeight());
		assertTrue(FluidStack.matches(new FluidStack(Fluids.WATER, 1000), primary.getStorageWrapper().getTankFluidHandler().getFluidInTank(0)));
		assertTrue(primary.getStorageWrapper().getUpgradeHandler().getStackInSlot(0).is(ModItems.PUMP_UPGRADE));
	}

	@Test
	void canExtendWithRejectsFluidForAnUnconfiguredLockedOwner() {
		try (MockedStatic<RegistryHelper> registry = registry()) {
			TankBlockEntity primary = group(1);
			primary.toggleLock();
			RegistryAccess registries = primary.getLevel().registryAccess();
			SimpleFluidContent before = MovingTankContents.snapshot(primary, registries).get(ModDataComponents.TANK_FLUID_MEMORY);
			ItemStack placed = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
			new TankItemStorageWrapper(placed).getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
			ItemStack originalPayload = placed.copy();

			boolean accepted = primary.canExtendWith(placed);

			assertFalse(accepted);
			assertEquals(SimpleFluidContent.EMPTY, before);
			assertEquals(1, primary.getHeight());
			assertTrue(primary.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).isEmpty());
			assertEquals(SimpleFluidContent.EMPTY, MovingTankContents.snapshot(primary, registries).get(ModDataComponents.TANK_FLUID_MEMORY));
			assertTrue(ItemStack.isSameItemSameComponents(originalPayload, placed));
		}
	}

	@Test
	void canExtendWithRejectsDifferentComponentsWithoutMutatingEitherOwner() {
		try (MockedStatic<RegistryHelper> registry = registry()) {
			FluidStack water = new FluidStack(Fluids.WATER, 1000);
			water.set(DataComponents.CUSTOM_NAME, Component.literal("Remembered fluid"));
			TankBlockEntity primary = emptyLockedOwnerRemembering(water);
			RegistryAccess registries = primary.getLevel().registryAccess();
			ItemStack originalOwner = MovingTankContents.snapshot(primary, registries);
			ItemStack incoming = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
			incoming.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(new FluidStack(Fluids.WATER, 1000)));
			ItemStack originalIncoming = incoming.copy();

			boolean accepted = primary.canExtendWith(incoming);

			assertFalse(accepted);
			assertEquals(1, primary.getHeight());
			assertTrue(primary.isLocked());
			assertTrue(primary.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).isEmpty());
			assertTrue(ItemStack.isSameItemSameComponents(originalOwner, MovingTankContents.snapshot(primary, registries)));
			assertTrue(ItemStack.isSameItemSameComponents(originalIncoming, incoming));
		}
	}

	@Test
	void extendWithKeepsTheLowerOwnersMemoryWhenIncomingFluidMatches() {
		try (MockedStatic<RegistryHelper> registry = registry()) {
			FluidStack water = new FluidStack(Fluids.WATER, 1000);
			water.set(DataComponents.CUSTOM_NAME, Component.literal("Remembered fluid"));
			TankBlockEntity primary = emptyLockedOwnerRemembering(water);
			ItemStack matching = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
			matching.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(water));

			primary.extendWith(matching);

			assertEquals(2, primary.getHeight());
			assertTrue(FluidStack.matches(water, primary.getStorageWrapper().getTankFluidHandler().getFluidInTank(0)));
			assertEquals(SimpleFluidContent.copyOf(water.copyWithAmount(1)),
					MovingTankContents.snapshot(primary, primary.getLevel().registryAccess()).get(ModDataComponents.TANK_FLUID_MEMORY));
		}
	}

	@Test
	void canExtendWithAcceptsTheExactRememberedFluid() {
		try (MockedStatic<RegistryHelper> registry = registry()) {
			FluidStack water = new FluidStack(Fluids.WATER, 1000);
			water.set(DataComponents.CUSTOM_NAME, Component.literal("Remembered fluid"));
			TankBlockEntity primary = emptyLockedOwnerRemembering(water);
			ItemStack matching = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
			matching.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(water));

			boolean accepted = primary.canExtendWith(matching);

			assertTrue(accepted);
		}
	}

	@Test
	void fillAcceptsTheRememberedFluidAfterDrainingAnExtendedTank() {
		try (MockedStatic<RegistryHelper> registry = registry()) {
			FluidStack water = new FluidStack(Fluids.WATER, 1000);
			water.set(DataComponents.CUSTOM_NAME, Component.literal("Remembered fluid"));
			TankBlockEntity primary = emptyLockedOwnerRemembering(water);
			ItemStack matching = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());
			matching.set(ModCoreDataComponents.FLUID_CONTENTS, SimpleFluidContent.copyOf(water));
			primary.extendWith(matching);
			IFluidHandler handler = primary.getStorageWrapper().getFluidAccess(primary::isLocked, false);
			handler.drain(1000, IFluidHandler.FluidAction.EXECUTE);

			int filled = handler.fill(water, IFluidHandler.FluidAction.EXECUTE);

			assertEquals(1000, filled);
			assertTrue(FluidStack.matches(water, handler.getFluidInTank(0)));
		}
	}

	private static TankBlockEntity emptyLockedOwnerRemembering(FluidStack fluid) {
		TankBlockEntity primary = group(1);
		TankFluidHandler handler = primary.getStorageWrapper().getTankFluidHandler();
		handler.fill(fluid, IFluidHandler.FluidAction.EXECUTE);
		primary.toggleLock();
		handler.drain(fluid.getAmount(), IFluidHandler.FluidAction.EXECUTE);
		return primary;
	}

	@Test
	void joinAboveTransfersTheUpperColumnsFluidAndUpgradesToTheNewLowerOwner() {
		try (MockedStatic<RegistryHelper> registry = registry()) {
			TankBlockEntity lower = group(1);
			TankBlockEntity upper = (TankBlockEntity) lower.getLevel().getBlockEntity(BlockPos.ZERO.above());
			upper.configureGroup(2);
			upper.getStorageWrapper().getUpgradeHandler().setStackInSlot(1, new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()));
			upper.getStorageWrapper().getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 50000), IFluidHandler.FluidAction.EXECUTE);
			lower.getStorageWrapper().getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 1000), IFluidHandler.FluidAction.EXECUTE);
			Optional<UUID> lowerId = lower.getStorageWrapper().getContentsUuid();

			lower.joinAbove();
			CompoundTag savedUpper = new CompoundTag();
			upper.saveAdditional(savedUpper, lower.getLevel().registryAccess());

			assertEquals(3, lower.getHeight());
			assertSame(lower, upper.getPrimary().orElseThrow());
			assertEquals(51000, lower.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
			assertEquals(192000, lower.getStorageWrapper().getCapacity());
			assertEquals(lowerId, lower.getStorageWrapper().getContentsUuid());
			assertTrue(lower.getStorageWrapper().getUpgradeHandler().getStackInSlot(1).is(ModItems.STACK_UPGRADE_TIER_1));
			assertFalse(savedUpper.contains(StorageBlockEntity.STORAGE_WRAPPER_TAG));
		}
	}

	@Test
	void canExtendWithLeavesMaximumHeightColumnsIndependent() {
		try (MockedStatic<RegistryHelper> registry = registry()) {
			TankBlockEntity fullHeight = group(TankTier.MAX_HEIGHT);
			ItemStack next = new ItemStack(ModBlocks.GOLD_TANK_ITEM.get());

			boolean canExtend = fullHeight.canExtendWith(next);

			assertFalse(canExtend);
			assertEquals(TankTier.MAX_HEIGHT, fullHeight.getHeight());
			assertEquals(160000, fullHeight.getStorageWrapper().getCapacity());
		}
	}

	@Test
	void onItemUseFirstRestoresTheUpperOwnerAfterCancelledPlacementBeneathIt() {
		try (MockedStatic<RegistryHelper> registry = registry()) {
			ServerLevel level = mock(ServerLevel.class);
			when(level.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
			when(level.dimension()).thenReturn(Level.OVERWORLD);
			when(level.hasChunkAt(any())).thenReturn(true);
			Map<BlockPos, TankBlockEntity> members = new HashMap<>();
			for (int index = 1; index <= 2; index++) {
				BlockPos pos = BlockPos.ZERO.above(index);
				TankBlockEntity segment = new TankBlockEntity(pos, ModBlocks.GOLD_TANK.get().defaultBlockState());
				segment.setLevel(level);
				members.put(pos, segment);
			}
			when(level.getBlockEntity(any())).thenAnswer(call -> members.get(call.getArgument(0)));
			when(level.getBlockState(any())).thenAnswer(call -> {
				BlockPos pos = call.getArgument(0);
				return pos.equals(BlockPos.ZERO.below())
						? Blocks.STONE.defaultBlockState()
						: members.containsKey(pos) ? ModBlocks.GOLD_TANK.get().defaultBlockState() : Blocks.AIR.defaultBlockState();
			});
			TankBlockEntity upper = members.get(BlockPos.ZERO.above());
			upper.configureGroup(2);
			upper.getStorageWrapper().getUpgradeHandler().setStackInSlot(1, new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()));
			upper.getStorageWrapper().getTankFluidHandler().fill(new FluidStack(Fluids.WATER, 50000), IFluidHandler.FluidAction.EXECUTE);
			Optional<UUID> upperId = upper.getStorageWrapper().getContentsUuid();
			ItemStack stack = spy(new ItemStack(ModBlocks.GOLD_TANK_ITEM.get()));
			BlockPlaceContext context = new BlockPlaceContext(level, null, InteractionHand.MAIN_HAND, stack,
					new BlockHitResult(Vec3.atCenterOf(BlockPos.ZERO.below()), Direction.UP, BlockPos.ZERO.below(), false));
			doAnswer(call -> {
				TankBlockEntity placed = new TankBlockEntity(BlockPos.ZERO, ModBlocks.GOLD_TANK.get().defaultBlockState());
				placed.setLevel(level);
				members.put(BlockPos.ZERO, placed);
				placed.joinAbove();
				members.remove(BlockPos.ZERO);
				return InteractionResult.FAIL;
			}).when(stack).useOn(context);

			InteractionResult result = ((TankBlockItem) stack.getItem()).onItemUseFirst(stack, context);

			assertEquals(InteractionResult.FAIL, result);
			assertTrue(upper.isPrimary());
			assertEquals(2, upper.getHeight());
			assertEquals(50000, upper.getStorageWrapper().getTankFluidHandler().getFluidInTank(0).getAmount());
			assertTrue(upper.getStorageWrapper().getUpgradeHandler().getStackInSlot(1).is(ModItems.STACK_UPGRADE_TIER_1));
			assertEquals(upperId, upper.getStorageWrapper().getContentsUuid());
			assertSame(upper, members.get(BlockPos.ZERO.above(2)).getPrimary().orElseThrow());
		}
	}

	private static TankBlockEntity group(int height) {
		ServerLevel level = mock(ServerLevel.class);
		when(level.registryAccess()).thenReturn(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
		when(level.hasChunkAt(any())).thenReturn(true);
		Map<BlockPos, TankBlockEntity> members = new HashMap<>();
		for (int index = 0; index < TankTier.MAX_HEIGHT; index++) {
			BlockPos pos = BlockPos.ZERO.above(index);
			TankBlockEntity tank = new TankBlockEntity(pos, ModBlocks.GOLD_TANK.get().defaultBlockState());
			tank.setLevel(level);
			members.put(pos, tank);
		}
		when(level.getBlockEntity(any())).thenAnswer(invocation -> members.get(invocation.getArgument(0)));
		TankBlockEntity primary = members.get(BlockPos.ZERO);
		primary.configureGroup(height);
		return primary;
	}

	private static MockedStatic<RegistryHelper> registry() {
		MockedStatic<RegistryHelper> registry = mockStatic(RegistryHelper.class, CALLS_REAL_METHODS);
		registry.when(RegistryHelper::getRegistryAccess).thenReturn(Optional.of(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY)));
		return registry;
	}
}
