package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageFluidHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.voiding.VoidType;
import net.p3pp3rf1y.sophisticatedstorage.settings.FluidMemorySettingsCategory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

import static org.junit.jupiter.api.Assertions.*;

class TankFluidHandlerTest {
	@Test
	void fillRejectsAnEmptyLockedTank() {
		TankFluidHandler handler = handler(new AtomicBoolean(true));

		int filled = handler.fill(componentWater(1000), FluidAction.EXECUTE);

		assertEquals(0, filled);
		assertTrue(handler.getFluidInTank(0).isEmpty());
	}

	@Test
	void fillWithExplicitLimitOverrideRejectsAnEmptyLockedTank() {
		TankFluidHandler handler = handler(new AtomicBoolean(true));

		int filled = handler.fill(componentWater(1000), FluidAction.EXECUTE, true);

		assertEquals(0, filled);
		assertTrue(handler.getFluidInTank(0).isEmpty());
	}

	@Test
	void fillUsesTheCurrentLockState() {
		AtomicBoolean locked = new AtomicBoolean(true);
		TankFluidHandler handler = handler(locked);
		locked.set(false);

		int filled = handler.fill(componentWater(1000), FluidAction.EXECUTE);

		assertEquals(1000, filled);
		assertTrue(FluidStack.matches(componentWater(1000), handler.getFluidInTank(0)));
	}

	@Test
	void fillRejectsDifferentComponentsWhileLocked() {
		AtomicBoolean locked = new AtomicBoolean(false);
		TankFluidHandler handler = handler(locked);
		handler.fill(componentWater(1000), FluidAction.EXECUTE);
		locked.set(true);

		int filled = handler.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE, true);

		assertEquals(0, filled);
		assertTrue(FluidStack.matches(componentWater(1000), handler.getFluidInTank(0)));
	}

	@Test
	void fillSimulationAcceptsMatchingLockedFluidWithoutMutation() {
		AtomicBoolean locked = new AtomicBoolean(false);
		TankFluidHandler handler = handler(locked);
		handler.fill(componentWater(1000), FluidAction.EXECUTE);
		locked.set(true);

		int filled = handler.fill(componentWater(1000), FluidAction.SIMULATE);

		assertEquals(1000, filled);
		assertTrue(FluidStack.matches(componentWater(1000), handler.getFluidInTank(0)));
	}

	@Test
	void drainPreservesMatchingComponentsWhileLocked() {
		AtomicBoolean locked = new AtomicBoolean(false);
		TankFluidHandler handler = handler(locked);
		handler.fill(componentWater(1000), FluidAction.EXECUTE);
		locked.set(true);

		FluidStack drained = handler.drain(componentWater(1000), FluidAction.EXECUTE, true);

		assertTrue(FluidStack.matches(componentWater(1000), drained));
		assertTrue(handler.getFluidInTank(0).isEmpty());
	}

	@Test
	void fillAcceptsRememberedComponentsAfterItsPreviousFluidWasDrained() {
		TankFluidHandler handler = emptiedLockedHandler();

		int accepted = handler.fill(componentWater(750), FluidAction.EXECUTE);

		assertEquals(750, accepted);
		assertTrue(FluidStack.matches(componentWater(750), handler.getFluidInTank(0)));
	}

	@Test
	void fillRejectsDifferentComponentsAfterItsPreviousFluidWasDrained() {
		TankFluidHandler handler = emptiedLockedHandler();

		int rejected = handler.fill(new FluidStack(Fluids.WATER, 1000), FluidAction.EXECUTE);

		assertEquals(0, rejected);
		assertTrue(handler.getFluidInTank(0).isEmpty());
	}

	@Test
	void isFluidValidRejectsDifferentComponentsInAnUnlockedView() {
		TankFluidHandler handler = emptiedLockedHandler();
		IStorageFluidHandler unlocked = TankFluidHandler.access(() -> handler, () -> false, false);

		boolean valid = unlocked.isFluidValid(0, new FluidStack(Fluids.WATER, 1000));

		assertFalse(valid);
	}

	private static TankFluidHandler emptiedLockedHandler() {
		AtomicBoolean locked = new AtomicBoolean(false);
		TankFluidHandler handler = handler(locked);
		handler.fill(componentWater(1000), FluidAction.EXECUTE);
		locked.set(true);
		handler.updateLockMemory(true);
		handler.drain(1000, FluidAction.EXECUTE);
		return handler;
	}

	@Test
	void isFluidValidAllowsPlayerInsertionIntoAnUnconfiguredLockedTank() {
		TankFluidHandler handler = handler(new AtomicBoolean(true));
		IStorageFluidHandler player = TankFluidHandler.access(() -> handler, () -> true, true);

		boolean valid = player.isFluidValid(0, componentWater(1000));

		assertTrue(valid);
	}

	@Test
	void fillSimulatesPlayerInsertionWithoutLearningOrStoringFluid() {
		TankFluidHandler handler = handler(new AtomicBoolean(true));
		IStorageFluidHandler player = TankFluidHandler.access(() -> handler, () -> true, true);
		FluidStack water = componentWater(1000);

		int simulated = player.fill(water, FluidAction.SIMULATE, false);

		assertEquals(1000, simulated);
		assertTrue(handler.getFluidInTank(0).isEmpty());
		assertFalse(handler.isFluidValid(0, water));
	}

	@Test
	void fillLearnsExactComponentsFromPlayerInsertionIntoAnUnconfiguredLockedTank() {
		TankWithMemory tank = tankWithMemory(() -> 8000, () -> true, (fluid, type) -> false, () -> {
		}, () -> {
		});
		TankFluidHandler handler = tank.handler();
		IStorageFluidHandler player = TankFluidHandler.access(() -> handler, () -> true, true);
		FluidStack water = componentWater(1000);

		int inserted = player.fill(water, FluidAction.EXECUTE, false);

		assertEquals(1000, inserted);
		assertTrue(FluidStack.matches(water, handler.getFluidInTank(0)));
		assertTrue(tank.memory().getRemembered().isSameFluidSameComponents(water));
	}

	@Test
	void drainPreservesTheExactComponentsLearnedFromPlayerInsertion() {
		TankFluidHandler handler = handler(new AtomicBoolean(true));
		IStorageFluidHandler player = TankFluidHandler.access(() -> handler, () -> true, true);
		FluidStack water = componentWater(1000);
		player.fill(water, FluidAction.EXECUTE, false);

		FluidStack drained = handler.drain(1000, FluidAction.EXECUTE);

		assertTrue(FluidStack.matches(water, drained));
		assertTrue(handler.getFluidInTank(0).isEmpty());
		assertTrue(handler.isFluidValid(0, water));
		assertFalse(handler.isFluidValid(0, new FluidStack(Fluids.WATER, 1000)));
	}

	@Test
	void updateLockMemoryClearsTheRememberedFluidWhenUnlocked() {
		TankFluidHandler handler = emptiedLockedHandler();

		handler.updateLockMemory(false);

		assertFalse(handler.isFluidValid(0, componentWater(1000)));
	}

	@Test
	void fillRejectsAnUnrelatedTagFallbackWhenLocked() {
		TankFluidHandler handler = handler(new AtomicBoolean(true));
		FluidStack water = componentWater(1000);
		int learned = TankFluidHandler.access(() -> handler, () -> true, true).fill(water, FluidAction.EXECUTE);
		handler.drain(1000, FluidAction.EXECUTE);

		int accepted = handler.fill(FluidTags.LAVA, 450, Fluids.LAVA, FluidAction.EXECUTE, true);

		assertEquals(1000, learned);
		assertEquals(0, accepted);
		assertTrue(handler.getFluidInTank(0).isEmpty());
	}

	@ParameterizedTest
	@EnumSource(value = VoidType.class, names = {"ALWAYS", "STORAGE_OVERFLOW"})
	void fillDoesNotLearnOrPublishAVoidOnlyPlayerTransfer(VoidType voidType) {
		AtomicInteger changes = new AtomicInteger();
		TankFluidHandler handler = create(() -> 0, () -> true, (fluid, type) -> type == voidType, changes::incrementAndGet, changes::incrementAndGet);
		FluidStack water = componentWater(1000);

		int accepted = TankFluidHandler.access(() -> handler, () -> true, true).fill(water, FluidAction.EXECUTE);

		assertEquals(1000, accepted);
		assertEquals(0, changes.get());
		assertTrue(handler.getFluidInTank(0).isEmpty());
		assertFalse(handler.isFluidValid(0, water));
	}

	@Test
	void fillDoesNotLearnWhenAlreadyFull() {
		FluidStack water = componentWater(1000);
		TankWithMemory tank = fullTankWithoutMemory(water);
		IStorageFluidHandler player = TankFluidHandler.access(tank::handler, () -> true, true);

		int rejected = player.fill(water, FluidAction.EXECUTE);

		assertEquals(0, rejected);
		assertTrue(FluidStack.matches(water, tank.handler().getFluidInTank(0)));
		assertTrue(tank.memory().getRemembered().isEmpty());
	}

	@Test
	void drainThroughAnUnlockedViewDoesNotTeachTheLockedTank() {
		FluidStack water = componentWater(1000);
		TankWithMemory tank = fullTankWithoutMemory(water);
		IStorageFluidHandler unlocked = TankFluidHandler.access(tank::handler, () -> false, false);

		FluidStack drained = unlocked.drain(1000, FluidAction.EXECUTE);

		assertTrue(FluidStack.matches(water, drained));
		assertTrue(tank.handler().getFluidInTank(0).isEmpty());
		assertTrue(tank.memory().getRemembered().isEmpty());
		assertFalse(tank.handler().isFluidValid(0, water));
	}

	private static TankWithMemory fullTankWithoutMemory(FluidStack water) {
		TankWithMemory tank = tankWithMemory(() -> 1000, () -> true, (fluid, type) -> false, () -> {
		}, () -> {
		});
		tank.handler().updateLockMemory(true);
		IStorageFluidHandler unlocked = TankFluidHandler.access(tank::handler, () -> false, false);
		assertEquals(1000, unlocked.fill(water, FluidAction.EXECUTE));
		return tank;
	}

	@Test
	void loadRestoresSavedFluidAmountAndComponents() {
		TankFluidHandler original = handler();
		original.fill(componentWater(1234), FluidAction.EXECUTE);
		RegistryAccess registries = RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
		CompoundTag saved = original.save(registries);
		TankFluidHandler restored = handler();

		restored.load(registries, saved);

		assertTrue(FluidStack.matches(componentWater(1234), restored.getFluidInTank(0)));
	}

	@Test
	void getFluidInTankReturnsADefensiveCopy() {
		TankFluidHandler handler = handler();
		handler.fill(componentWater(1234), FluidAction.EXECUTE);
		FluidStack view = handler.getFluidInTank(0);

		view.shrink(1000);

		assertTrue(FluidStack.matches(componentWater(1234), handler.getFluidInTank(0)));
	}

	@Test
	void fillDoesNotRetainTheCallerFluidStack() {
		TankFluidHandler handler = handler();
		FluidStack water = componentWater(1234);
		handler.fill(water, FluidAction.EXECUTE);

		water.shrink(1000);

		assertTrue(FluidStack.matches(componentWater(1234), handler.getFluidInTank(0)));
	}

	@ParameterizedTest
	@CsvSource({"0, EXECUTE, 1, 1", "1, EXECUTE, 1, 0", "2, SIMULATE, 0, 0"})
	void fillPersistsMutationsAndOnlySynchronizesVisibleChanges(int initialAmount, FluidAction action, int expectedSaves, int expectedUpdates) {
		MutationTracking tank = new MutationTracking();
		tank.startWithWater(initialAmount);

		tank.handler.fill(new FluidStack(Fluids.WATER, 1), action);

		assertEquals(expectedSaves, tank.saves.get());
		assertEquals(expectedUpdates, tank.updates.get());
	}

	@Test
	void drainPersistsAndSynchronizesTheLastFluidRemoval() {
		MutationTracking tank = new MutationTracking();
		tank.startWithWater(2);

		tank.handler.drain(2, FluidAction.EXECUTE);

		assertEquals(1, tank.saves.get());
		assertEquals(1, tank.updates.get());
	}

	@Test
	void fillPersistsAndSynchronizesTheFirstLava() {
		MutationTracking tank = new MutationTracking();

		tank.handler.fill(new FluidStack(Fluids.LAVA, 1), FluidAction.EXECUTE);

		assertEquals(1, tank.saves.get());
		assertEquals(1, tank.updates.get());
	}

	private static final class MutationTracking {
		private final AtomicInteger saves = new AtomicInteger();
		private final AtomicInteger updates = new AtomicInteger();
		private final TankFluidHandler handler = create(() -> 8000, () -> false, (fluid, type) -> false, saves::incrementAndGet, updates::incrementAndGet);

		private void startWithWater(int amount) {
			handler.fill(new FluidStack(Fluids.WATER, amount), FluidAction.EXECUTE);
			saves.set(0);
			updates.set(0);
		}
	}

	@ParameterizedTest
	@CsvSource({"EXECUTE, 1000", "SIMULATE, 0"})
	void fillVoidsMatchingOverflowAndHonorsSimulation(FluidAction action, int expectedStored) {
		TankFluidHandler handler = overflowingHandler(new AtomicBoolean(false));

		int filled = handler.fill(new FluidStack(Fluids.WATER, 2500), action);

		assertEquals(2500, filled);
		assertEquals(expectedStored, handler.getFluidInTank(0).getAmount());
	}

	@Test
	void fillRejectsDifferentFluidEvenWhenOverflowVoidingIsEnabled() {
		TankFluidHandler handler = overflowingHandler(new AtomicBoolean(false));
		handler.fill(new FluidStack(Fluids.WATER, 2500), FluidAction.EXECUTE);

		int filled = handler.fill(new FluidStack(Fluids.LAVA, 2500), FluidAction.EXECUTE);

		assertEquals(0, filled);
		assertEquals(1000, handler.getFluidInTank(0).getAmount());
	}

	@Test
	void fillDoesNotBypassAnEmptyLockWhenOverflowVoidingIsEnabled() {
		AtomicBoolean locked = new AtomicBoolean(false);
		TankFluidHandler handler = overflowingHandler(locked);
		handler.fill(new FluidStack(Fluids.WATER, 2500), FluidAction.EXECUTE);
		handler.drain(1000, FluidAction.EXECUTE);
		locked.set(true);

		int filled = handler.fill(new FluidStack(Fluids.WATER, 2500), FluidAction.EXECUTE);

		assertEquals(0, filled);
		assertTrue(handler.getFluidInTank(0).isEmpty());
	}

	private static TankFluidHandler overflowingHandler(AtomicBoolean locked) {
		return create(() -> 1000, locked::get, (fluid, type) -> type == VoidType.STORAGE_OVERFLOW && fluid.is(Fluids.WATER), () -> {
		}, () -> {
		});
	}

	private static TankFluidHandler handler() {
		return handler(new AtomicBoolean(false));
	}

	private static TankFluidHandler handler(AtomicBoolean locked) {
		return create(() -> 8000, locked::get, (fluid, type) -> false, () -> {
		}, () -> {
		});
	}

	static TankFluidHandler create(IntSupplier capacity, BooleanSupplier locked, BiPredicate<FluidStack, VoidType> shouldVoid, Runnable save,
			Runnable refresh) {
		return tankWithMemory(capacity, locked, shouldVoid, save, refresh).handler();
	}

	private static TankWithMemory tankWithMemory(IntSupplier capacity, BooleanSupplier locked, BiPredicate<FluidStack, VoidType> shouldVoid, Runnable save,
			Runnable refresh) {
		FluidMemorySettingsCategory memory = new FluidMemorySettingsCategory(new CompoundTag(), tag -> {
		}, () -> RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
		TankFluidHandler handler = new TankFluidHandler(capacity, () -> Integer.MAX_VALUE, () -> ItemStack.EMPTY, locked, memory, shouldVoid, save, refresh);
		return new TankWithMemory(handler, memory);
	}

	private record TankWithMemory(TankFluidHandler handler, FluidMemorySettingsCategory memory) {
	}

	private static FluidStack componentWater(int amount) {
		FluidStack water = new FluidStack(Fluids.WATER, amount);
		CompoundTag data = new CompoundTag();
		data.putString("identity", "test");
		water.set(DataComponents.CUSTOM_DATA, CustomData.of(data));
		return water;
	}
}
