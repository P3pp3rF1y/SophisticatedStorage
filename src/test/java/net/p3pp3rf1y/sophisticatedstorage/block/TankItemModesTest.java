package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.p3pp3rf1y.sophisticatedcore.init.ModCoreDataComponents;
import net.p3pp3rf1y.sophisticatedcore.util.RegistryHelper;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.init.ModDataComponents;
import net.p3pp3rf1y.sophisticatedstorage.init.ModItems;
import net.p3pp3rf1y.sophisticatedstorage.item.TankBlockItem;
import net.p3pp3rf1y.sophisticatedstorage.item.TankBlockItem.Mode;
import net.p3pp3rf1y.sophisticatedstorage.network.ScrolledToolPayload;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.MockedStatic;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class TankItemModesTest {
	private static final BlockPos POS = new BlockPos(4, 70, 4);
	private static final BlockHitResult HIT = new BlockHitResult(Vec3.atCenterOf(POS), Direction.UP, POS, false);
	private MockedStatic<RegistryHelper> registry;

	@BeforeAll
	static void bootstrap() throws ReflectiveOperationException {
		StorageLinkedCapabilitiesTest.bootstrapMinecraft();
	}

	@AfterAll
	static void clearConfig() {
		StorageLinkedCapabilitiesTest.clearConfig();
	}

	@BeforeEach
	void mockRegistryAccess() {
		registry = registry();
	}

	@AfterEach
	void closeRegistryMock() {
		registry.close();
	}

	@ParameterizedTest
	@CsvSource({"PLACE_TANK,true,COLLECT_FLUID", "COLLECT_FLUID,true,DISPENSE_FLUID", "DISPENSE_FLUID,true,PLACE_TANK", "PLACE_TANK,false,DISPENSE_FLUID"})
	void handlePayloadCyclesTheSelectedMode(Mode initial, boolean next, Mode expected) {
		Fixture fixture = fixture(initial);
		IPayloadContext context = mock(IPayloadContext.class);
		when(context.player()).thenReturn(fixture.player);
		when(fixture.player.getMainHandItem()).thenAnswer(invocation -> fixture.held.get());

		ScrolledToolPayload.handlePayload(new ScrolledToolPayload(next), context);

		assertEquals(expected, TankBlockItem.getMode(fixture.held.get()));
	}

	@Test
	void getHighlightTipPreservesTheNameAndIncludesTheMode() {
		Fixture fixture = fixture(Mode.PLACE_TANK);
		ItemStack stack = fixture.held.get();
		Component name = Component.literal("Portable tank");

		Component initial = fixture.item.getHighlightTip(stack, name);

		assertEquals("Portable tank", name.getString());
		assertTrue(initial.getString().startsWith(name.getString()));
		assertTrue(initial.getSiblings().contains(TankBlockItem.getModeMessage(stack)));
	}

	@Test
	void getHighlightTipChangesWhenTheModeChanges() {
		Fixture fixture = fixture(Mode.PLACE_TANK);
		ItemStack stack = fixture.held.get();
		Component name = Component.literal("Portable tank");
		Component initial = fixture.item.getHighlightTip(stack, name);
		TankBlockItem.cycleMode(stack, true);

		Component result = fixture.item.getHighlightTip(stack.copy(), name);

		assertNotEquals(initial, result);
		assertTrue(result.getSiblings().contains(TankBlockItem.getModeMessage(stack)));
	}

	@Test
	void getHighlightTipDoesNotChangeWhenFluidIsAdded() {
		Fixture fixture = fixture(Mode.PLACE_TANK);
		ItemStack stack = fixture.held.get();
		Component name = Component.literal("Portable tank");
		Component initial = fixture.item.getHighlightTip(stack, name);
		TankItemStorageWrapper.getCapability(stack).fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		Component result = fixture.item.getHighlightTip(stack.copy(), name);

		assertEquals(initial, result);
		assertTrue(result.getSiblings().contains(TankBlockItem.getModeMessage(stack)));
	}

	@ParameterizedTest
	@MethodSource("containerTransfers")
	void useTransfersOnlyInTheSelectedDirectionAndRejectsMismatches(ContainerTransfer params) {
		Fixture fixture = fixture(params.mode);
		TankItemStorageWrapper.getCapability(fixture.held.get()).fill(params.held.copy(), FluidAction.EXECUTE);
		TankFluidHandler target = handler(8000);
		target.fill(params.target.copy(), FluidAction.EXECUTE);
		when(fixture.level.getCapability(Capabilities.FluidHandler.BLOCK, POS, Direction.UP)).thenReturn(target);

		InteractionResult result = fixture.use();

		assertEquals(params.result, result);
		assertEquals(params.heldAfter, contents(fixture).getAmount());
		assertEquals(params.targetAfter, target.getFluidInTank(0).getAmount());
		verify(fixture.level, never()).setBlock(any(), any(), anyInt());
	}

	private static Stream<ContainerTransfer> containerTransfers() {
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		FluidStack differentWater = new FluidStack(Fluids.WATER, 2000);
		differentWater.set(DataComponents.CUSTOM_DATA, CustomData.of(new CompoundTag()));
		return Stream.of(new ContainerTransfer(Mode.COLLECT_FLUID, FluidStack.EMPTY, new FluidStack(Fluids.WATER, 3000), InteractionResult.SUCCESS, 1000, 2000),
				new ContainerTransfer(Mode.COLLECT_FLUID, water, FluidStack.EMPTY, InteractionResult.FAIL, 1000, 0),
				new ContainerTransfer(Mode.DISPENSE_FLUID, water, FluidStack.EMPTY, InteractionResult.SUCCESS, 0, 1000),
				new ContainerTransfer(Mode.DISPENSE_FLUID, FluidStack.EMPTY, water, InteractionResult.FAIL, 0, 1000),
				new ContainerTransfer(Mode.COLLECT_FLUID, water, new FluidStack(Fluids.LAVA, 2000), InteractionResult.FAIL, 1000, 2000),
				new ContainerTransfer(Mode.DISPENSE_FLUID, water, new FluidStack(Fluids.LAVA, 2000), InteractionResult.FAIL, 1000, 2000),
				new ContainerTransfer(Mode.COLLECT_FLUID, water, differentWater, InteractionResult.FAIL, 1000, 2000),
				new ContainerTransfer(Mode.DISPENSE_FLUID, water, differentWater, InteractionResult.FAIL, 1000, 2000));
	}

	@Test
	void fillCannotAutomateAnUnconfiguredLockedPlacedTank() {
		Fixture fixture = fixture(Mode.DISPENSE_FLUID);
		TankBlockEntity target = lockedPlacedTank(fixture);
		IFluidHandler automation = target.getLiveFluidAccess(false).orElseThrow();

		int simulated = automation.fill(portableTankWater(), FluidAction.SIMULATE);

		assertEquals(0, simulated);
	}

	@Test
	void useDispensesExactFluidIntoAnUnconfiguredLockedPlacedTank() {
		Fixture fixture = fixture(Mode.DISPENSE_FLUID);
		TankBlockEntity target = lockedPlacedTank(fixture);
		FluidStack water = portableTankWater();
		TankItemStorageWrapper.getCapability(fixture.held.get()).fill(water, FluidAction.EXECUTE);

		InteractionResult result = fixture.use();

		assertEquals(InteractionResult.SUCCESS, result);
		assertTrue(contents(fixture).isEmpty());
		assertTrue(FluidStack.matches(water, target.getLiveFluidAccess(false).orElseThrow().getFluidInTank(0)));
	}

	@Test
	void fillRejectsPlainWaterAfterDrainingTheFluidLearnedFromAPortableTank() {
		Fixture fixture = fixture(Mode.DISPENSE_FLUID);
		TankBlockEntity target = lockedPlacedTank(fixture);
		TankItemStorageWrapper.getCapability(fixture.held.get()).fill(portableTankWater(), FluidAction.EXECUTE);
		fixture.use();
		IFluidHandler automation = target.getLiveFluidAccess(false).orElseThrow();
		automation.drain(1000, FluidAction.EXECUTE);

		int filled = automation.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(0, filled);
		assertTrue(automation.getFluidInTank(0).isEmpty());
	}

	@Test
	void fillAcceptsExactWaterAfterDrainingTheFluidLearnedFromAPortableTank() {
		Fixture fixture = fixture(Mode.DISPENSE_FLUID);
		TankBlockEntity target = lockedPlacedTank(fixture);
		FluidStack water = portableTankWater();
		TankItemStorageWrapper.getCapability(fixture.held.get()).fill(water, FluidAction.EXECUTE);
		fixture.use();
		IFluidHandler automation = target.getLiveFluidAccess(false).orElseThrow();
		automation.drain(1000, FluidAction.EXECUTE);

		int filled = automation.fill(water, FluidAction.EXECUTE);

		assertEquals(1000, filled);
		assertTrue(FluidStack.matches(water, automation.getFluidInTank(0)));
	}

	private static TankBlockEntity lockedPlacedTank(Fixture fixture) {
		BlockState state = ModBlocks.IRON_TANK.get().defaultBlockState();
		TankBlockEntity target = new TankBlockEntity(POS, state);
		target.setLevel(fixture.level);
		RegistryAccess registries = RegistryHelper.getRegistryAccess().orElseThrow();
		when(fixture.level.registryAccess()).thenReturn(registries);
		when(fixture.level.getBlockEntity(POS)).thenReturn(target);
		when(fixture.level.getBlockState(POS)).thenReturn(state);
		target.toggleLock();
		return target;
	}

	private static FluidStack portableTankWater() {
		FluidStack water = new FluidStack(Fluids.WATER, 1000);
		water.set(DataComponents.CUSTOM_NAME, Component.literal("Portable tank transfer"));
		return water;
	}

	private record ContainerTransfer(Mode mode, FluidStack held, FluidStack target, InteractionResult result, int heldAfter, int targetAfter) {
	}

	@ParameterizedTest
	@CsvSource({"15500, FAIL, false, 15500, 0", "15000, SUCCESS, true, 16000, 1"})
	void useCollectsAWorldSourceOnlyWhenAWholeBucketFits(int initialAmount, InteractionResult expected, boolean sourceRemoved, int expectedAmount, int sounds) {
		Fixture fixture = fixture(Mode.COLLECT_FLUID);
		AtomicReference<BlockState> source = new AtomicReference<>(Blocks.WATER.defaultBlockState());
		when(fixture.level.getBlockState(POS)).thenAnswer(invocation -> source.get());
		when(fixture.level.getFluidState(POS)).thenAnswer(invocation -> source.get().getFluidState());
		when(fixture.level.setBlock(eq(POS), any(), anyInt())).thenAnswer(invocation -> {
			source.set(invocation.getArgument(1));
			return true;
		});
		IFluidHandlerItem itemHandler = TankItemStorageWrapper.getCapability(fixture.held.get());
		itemHandler.fill(new FluidStack(Fluids.WATER, initialAmount), FluidAction.EXECUTE);

		InteractionResult result = fixture.use();

		assertEquals(expected, result);
		assertEquals(sourceRemoved, source.get().isAir());
		assertEquals(expectedAmount, contents(fixture).getAmount());
		verify(fixture.level, times(sounds)).playSound(null, POS, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
	}

	@ParameterizedTest
	@CsvSource({"16000, SUCCESS, true, 15000, 1", "500, FAIL, false, 500, 0"})
	void useDispensesOnlyWholeBucketsIntoTheWorld(int initialAmount, InteractionResult expected, boolean waterPlaced, int expectedAmount, int sounds) {
		Fixture fixture = fixture(Mode.DISPENSE_FLUID);
		TankItemStorageWrapper.getCapability(fixture.held.get()).fill(new FluidStack(Fluids.WATER, initialAmount), FluidAction.EXECUTE);
		AtomicReference<BlockState> destination = new AtomicReference<>(Blocks.AIR.defaultBlockState());
		when(fixture.level.getBlockState(POS.above())).thenAnswer(invocation -> destination.get());
		when(fixture.level.isEmptyBlock(POS.above())).thenAnswer(invocation -> destination.get().isAir());
		when(fixture.level.setBlock(eq(POS.above()), any(), anyInt())).thenAnswer(invocation -> {
			destination.set(invocation.getArgument(1));
			return true;
		});

		InteractionResult result = fixture.use();

		assertEquals(expected, result);
		assertEquals(waterPlaced, destination.get().is(Blocks.WATER));
		assertEquals(expectedAmount, contents(fixture).getAmount());
		verify(fixture.level, times(sounds)).playSound(fixture.player, POS.above(), SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0F, 1.0F);
		verify(fixture.player, times(sounds)).playNotifySound(SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0F, 1.0F);
		verify(fixture.level, never()).playSound(isNull(), eq(POS.above()), any(), any(), anyFloat(), anyFloat());
	}

	@ParameterizedTest
	@MethodSource("collectSounds")
	void usePlaysTheMatchingSoundWhenCollectingFromAContainer(FluidStack fluid, SoundEvent sound, InteractionResult expected, int sounds) {
		Fixture fixture = fixture(Mode.COLLECT_FLUID);
		TankFluidHandler target = handler(8000);
		target.fill(fluid, FluidAction.EXECUTE);
		when(fixture.level.getCapability(Capabilities.FluidHandler.BLOCK, POS, Direction.UP)).thenReturn(target);

		InteractionResult result = fixture.use();

		assertEquals(expected, result);
		verify(fixture.level, times(sounds)).playSound(null, POS, sound, SoundSource.BLOCKS, 1.0F, 1.0F);
	}

	@ParameterizedTest
	@MethodSource("dispenseSounds")
	void usePlaysTheMatchingSoundWhenDispensingIntoAContainer(FluidStack fluid, SoundEvent sound, InteractionResult expected, int sounds) {
		Fixture fixture = fixture(Mode.DISPENSE_FLUID);
		TankItemStorageWrapper.getCapability(fixture.held.get()).fill(fluid, FluidAction.EXECUTE);
		when(fixture.level.getCapability(Capabilities.FluidHandler.BLOCK, POS, Direction.UP)).thenReturn(handler(8000));

		InteractionResult result = fixture.use();

		assertEquals(expected, result);
		verify(fixture.level, times(sounds)).playSound(null, POS, sound, SoundSource.BLOCKS, 1.0F, 1.0F);
	}

	private static Stream<Arguments> collectSounds() {
		return Stream.of(Arguments.of(new FluidStack(Fluids.WATER, 1000), SoundEvents.BUCKET_FILL, InteractionResult.SUCCESS, 1),
				Arguments.of(new FluidStack(Fluids.LAVA, 1000), SoundEvents.BUCKET_FILL_LAVA, InteractionResult.SUCCESS, 1),
				Arguments.of(FluidStack.EMPTY, SoundEvents.BUCKET_FILL, InteractionResult.FAIL, 0));
	}

	private static Stream<Arguments> dispenseSounds() {
		return Stream.of(Arguments.of(new FluidStack(Fluids.WATER, 1000), SoundEvents.BUCKET_EMPTY, InteractionResult.SUCCESS, 1),
				Arguments.of(new FluidStack(Fluids.LAVA, 1000), SoundEvents.BUCKET_EMPTY_LAVA, InteractionResult.SUCCESS, 1),
				Arguments.of(FluidStack.EMPTY, SoundEvents.BUCKET_EMPTY_LAVA, InteractionResult.FAIL, 0));
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void useCollectsIntoExactlyOneStackedTankEvenInCreative(boolean creative) {
		try (MockedStatic<ItemHandlerHelper> delivery = mockStatic(ItemHandlerHelper.class, CALLS_REAL_METHODS)) {
			Fixture fixture = fixture(Mode.COLLECT_FLUID);
			when(fixture.player.isCreative()).thenReturn(creative);
			fixture.held.get().setCount(64);
			AtomicReference<ItemStack> received = new AtomicReference<>();
			delivery.when(() -> ItemHandlerHelper.giveItemToPlayer(eq(fixture.player), any())).thenAnswer(invocation -> {
				received.set(invocation.getArgument(1));
				return null;
			});
			TankFluidHandler target = handler(8000);
			target.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
			when(fixture.level.getCapability(Capabilities.FluidHandler.BLOCK, POS, Direction.UP)).thenReturn(target);

			InteractionResult result = fixture.use();

			assertEquals(InteractionResult.SUCCESS, result);
			assertEquals(63, fixture.held.get().getCount());
			assertFalse(fixture.held.get().has(ModCoreDataComponents.FLUID_CONTENTS));
			assertEquals(1, received.get().getCount());
			assertEquals(1000, TankItemStorageWrapper.getCapability(received.get()).getFluidInTank(0).getAmount());
			assertTrue(target.getFluidInTank(0).isEmpty());
		}
	}

	@ParameterizedTest
	@ValueSource(booleans = {false, true})
	void useDispensesWithoutDuplicatingFluidInCreative(boolean creative) {
		Fixture fixture = fixture(Mode.DISPENSE_FLUID);
		when(fixture.player.isCreative()).thenReturn(creative);
		TankItemStorageWrapper.getCapability(fixture.held.get()).fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
		TankFluidHandler target = handler(8000);
		when(fixture.level.getCapability(Capabilities.FluidHandler.BLOCK, POS, Direction.UP)).thenReturn(target);

		InteractionResult result = fixture.use();

		assertEquals(InteractionResult.SUCCESS, result);
		assertTrue(contents(fixture).isEmpty());
		assertEquals(1000, target.getFluidInTank(0).getAmount());
		assertEquals(1, fixture.held.get().getCount());
	}

	@Test
	void onItemUseFirstTransfersFluidBeforeBlockInteraction() {
		Fixture fixture = fixture(Mode.COLLECT_FLUID);
		TankFluidHandler target = handler(8000);
		target.fill(new FluidStack(Fluids.WATER, 2000), FluidAction.EXECUTE);
		when(fixture.level.getCapability(Capabilities.FluidHandler.BLOCK, POS, Direction.UP)).thenReturn(target);
		UseOnContext context = new UseOnContext(fixture.level, fixture.player, InteractionHand.MAIN_HAND, fixture.held.get(), HIT);

		InteractionResult result = fixture.item.onItemUseFirst(fixture.held.get(), context);

		assertEquals(InteractionResult.SUCCESS, result);
		assertEquals(1000, target.getFluidInTank(0).getAmount());
		verify(fixture.level, never()).setBlock(any(), any(), anyInt());
	}

	@ParameterizedTest
	@EnumSource(value = Mode.class, names = {"COLLECT_FLUID", "DISPENSE_FLUID"})
	void useOnDoesNotPlaceTanksInFluidModes(Mode mode) {
		Fixture fixture = fixture(mode);
		UseOnContext context = new UseOnContext(fixture.level, fixture.player, InteractionHand.MAIN_HAND, fixture.held.get(), HIT);

		InteractionResult result = fixture.item.useOn(context);

		assertEquals(InteractionResult.FAIL, result);
		verify(fixture.level, never()).setBlock(any(), any(), anyInt());
	}

	@Test
	void useRejectsTransfersWithoutPermission() {
		Fixture fixture = fixture(Mode.COLLECT_FLUID);
		TankFluidHandler target = handler(8000);
		target.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);
		when(fixture.level.getCapability(Capabilities.FluidHandler.BLOCK, POS, Direction.UP)).thenReturn(target);
		when(fixture.level.mayInteract(fixture.player, POS)).thenReturn(false);

		InteractionResult result = fixture.use();

		assertEquals(InteractionResult.FAIL, result);
		assertEquals(1000, target.getFluidInTank(0).getAmount());
		assertTrue(contents(fixture).isEmpty());
	}

	@Test
	void useLeavesPlaceModeToNormalBlockPlacement() {
		Fixture fixture = fixture(Mode.PLACE_TANK);

		InteractionResult result = fixture.use();

		assertEquals(InteractionResult.PASS, result);
		verify(fixture.level, never()).setBlock(any(), any(), anyInt());
	}

	@ParameterizedTest
	@EnumSource(value = Mode.class, names = {"COLLECT_FLUID", "DISPENSE_FLUID"})
	void cycleModeLeavesPackedTankWithSavedFluidModeInPlacement(Mode savedMode) {
		Fixture fixture = fixture(savedMode);
		ItemStack held = fixture.held.get();
		held.set(ModDataComponents.PACKED, true);

		TankBlockItem.cycleMode(held, true);

		assertEquals(savedMode, held.get(ModDataComponents.TANK_ITEM_MODE));
		assertEquals(Mode.PLACE_TANK, TankBlockItem.getMode(held));
	}

	@ParameterizedTest
	@EnumSource(value = Mode.class, names = {"COLLECT_FLUID", "DISPENSE_FLUID"})
	void useLeavesPackedTankWithSavedFluidModeToPlacement(Mode savedMode) {
		Fixture fixture = fixture(savedMode);
		ItemStack held = fixture.held.get();
		held.set(ModDataComponents.PACKED, true);

		InteractionResult result = fixture.use();

		assertEquals(InteractionResult.PASS, result);
		assertEquals(savedMode, held.get(ModDataComponents.TANK_ITEM_MODE));
		verify(fixture.level, never()).setBlock(any(), any(), anyInt());
	}

	@ParameterizedTest
	@EnumSource(value = Mode.class, names = {"COLLECT_FLUID", "DISPENSE_FLUID"})
	void getCapabilityDoesNotExposePackedTanksWithSavedFluidModes(Mode savedMode) {
		Fixture fixture = fixture(savedMode);
		ItemStack held = fixture.held.get();
		held.set(ModDataComponents.PACKED, true);

		IFluidHandlerItem capability = TankItemStorageWrapper.getCapability(held);

		assertNull(capability);
	}

	@Test
	void appendHoverTextCombinesPersistedFluidAndCapacity() {
		Fixture fixture = fixture(Mode.PLACE_TANK);
		TankItemStorageWrapper.getCapability(fixture.held.get()).fill(new FluidStack(Fluids.WATER, 12_000), FluidAction.EXECUTE);
		List<Component> tooltip = new ArrayList<>();

		fixture.item.appendHoverText(fixture.held.get(), Item.TooltipContext.EMPTY, tooltip, mock(TooltipFlag.class));

		TranslatableContents fluid = assertInstanceOf(TranslatableContents.class, tooltip.get(1).getContents());
		assertEquals("item.sophisticatedcore.storage.tooltip.fluid_with_capacity", fluid.getKey());
		assertEquals(String.format("%,d", 12_000), fluid.getArgs()[0]);
		assertEquals(String.format("%,d", 16_000), fluid.getArgs()[1]);
		assertEquals(3, tooltip.size());
	}

	@Test
	void appendHoverTextRetainsCapacityAndModeAfterTheLastDrain() {
		Fixture fixture = fixture(Mode.PLACE_TANK);
		TankItemStorageWrapper.getCapability(fixture.held.get()).fill(new FluidStack(Fluids.WATER, 12_000), FluidAction.EXECUTE);
		TankItemStorageWrapper.getCapability(fixture.held.get()).drain(12_000, FluidAction.EXECUTE);
		List<Component> tooltip = new ArrayList<>();

		fixture.item.appendHoverText(fixture.held.get(), Item.TooltipContext.EMPTY, tooltip, mock(TooltipFlag.class));

		assertEquals(3, tooltip.size());
		assertEquals("item.sophisticatedstorage.tank.mode", assertInstanceOf(TranslatableContents.class, tooltip.getFirst().getContents()).getKey());
		TranslatableContents empty = assertInstanceOf(TranslatableContents.class, tooltip.get(1).getContents());
		assertEquals("item.sophisticatedstorage.tank.tooltip.capacity", empty.getKey());
		assertArrayEquals(new Object[]{String.format("%,d", 16_000)}, empty.getArgs());
	}

	@Test
	void appendHoverTextIncludesHeightAndStackUpgradeCapacity() {
		Fixture fixture = fixture(Mode.PLACE_TANK);
		fixture.held.get().set(ModDataComponents.TANK_HEIGHT, 3);
		new TankItemStorageWrapper(fixture.held.get()).getUpgradeHandler().setStackInSlot(0, new ItemStack(ModItems.STACK_UPGRADE_TIER_1.get()));
		List<Component> tooltip = new ArrayList<>();

		fixture.item.appendHoverText(fixture.held.get(), Item.TooltipContext.EMPTY, tooltip, mock(TooltipFlag.class));

		assertArrayEquals(new Object[]{String.format("%,d", 96_000)}, assertInstanceOf(TranslatableContents.class, tooltip.get(1).getContents()).getArgs());
	}

	@Test
	void appendHoverTextShowsCapacityWithoutWorldRegistryAccess() {
		registry.when(RegistryHelper::getRegistryAccess).thenReturn(Optional.empty());
		List<Component> tooltip = new ArrayList<>();

		ModBlocks.TANK_ITEM.get().appendHoverText(new ItemStack(ModBlocks.TANK_ITEM.get()), Item.TooltipContext.EMPTY, tooltip, mock(TooltipFlag.class));

		TranslatableContents capacity = assertInstanceOf(TranslatableContents.class, tooltip.get(1).getContents());
		assertEquals("item.sophisticatedstorage.tank.tooltip.capacity", capacity.getKey());
		assertArrayEquals(new Object[]{String.format("%,d", 8_000)}, capacity.getArgs());
	}

	private static FluidStack contents(Fixture fixture) {
		return TankItemStorageWrapper.getCapability(fixture.held.get()).getFluidInTank(0);
	}

	private static TankFluidHandler handler(int capacity) {
		return TankFluidHandlerTest.create(() -> capacity, () -> false, (fluid, type) -> false, () -> {
		}, () -> {
		});
	}

	private static MockedStatic<RegistryHelper> registry() {
		MockedStatic<RegistryHelper> registry = mockStatic(RegistryHelper.class, CALLS_REAL_METHODS);
		registry.when(RegistryHelper::getRegistryAccess).thenReturn(Optional.of(RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY)));
		return registry;
	}

	private static Fixture fixture(Mode mode) {
		ServerLevel level = mock(ServerLevel.class);
		Player player = mock(Player.class);
		AtomicReference<ItemStack> held = new AtomicReference<>(new ItemStack(ModBlocks.IRON_TANK_ITEM.get()));
		held.get().set(ModDataComponents.TANK_ITEM_MODE, mode);
		when(player.getItemInHand(InteractionHand.MAIN_HAND)).thenAnswer(invocation -> held.get());
		doAnswer(invocation -> {
			held.set(invocation.getArgument(1));
			return null;
		}).when(player).setItemInHand(eq(InteractionHand.MAIN_HAND), any());
		when(player.getEyePosition()).thenReturn(Vec3.ZERO);
		when(player.calculateViewVector(anyFloat(), anyFloat())).thenReturn(new Vec3(0, 0, 1));
		when(player.mayUseItemAt(any(), any(), any())).thenReturn(true);
		when(level.clip(any(ClipContext.class))).thenReturn(HIT);
		when(level.mayInteract(eq(player), any())).thenReturn(true);
		when(level.getBlockState(any())).thenReturn(Blocks.STONE.defaultBlockState());
		when(level.dimensionType()).thenReturn(mock(DimensionType.class));
		return new Fixture(level, player, held, ModBlocks.IRON_TANK_ITEM.get());
	}

	private record Fixture(ServerLevel level, Player player, AtomicReference<ItemStack> held, TankBlockItem item) {
		InteractionResult use() {
			return item.use(level, player, InteractionHand.MAIN_HAND).getResult();
		}
	}
}
