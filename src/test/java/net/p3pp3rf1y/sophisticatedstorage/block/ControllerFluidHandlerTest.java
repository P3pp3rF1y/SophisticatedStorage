package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static net.minecraftforge.fluids.capability.IFluidHandler.FluidAction.*;
import static org.junit.jupiter.api.Assertions.*;

class ControllerFluidHandlerTest {
	@BeforeAll
	static void bootstrapMinecraft() {
		StorageTankTestBootstrap.bootstrapMinecraft();
	}

	@ParameterizedTest
	@EnumSource(IFluidHandler.FluidAction.class)
	void fillPrefersMatchingBeforeEmptyAndHonorsSimulation(IFluidHandler.FluidAction action) {
		TankFluidHandler empty = tank();
		TankFluidHandler matching = tank();
		matching.fill(new FluidStack(Fluids.WATER, 600), EXECUTE);
		ControllerFluidHandler controller = new ControllerFluidHandler(() -> List.of(empty, matching));

		int filled = controller.fill(new FluidStack(Fluids.WATER, 700), action);

		assertEquals(700, filled);
		assertEquals(action.execute() ? 1000 : 600, matching.getFluidInTank(0).getAmount());
		assertEquals(action.execute() ? 300 : 0, empty.getFluidInTank(0).getAmount());
	}

	@ParameterizedTest
	@EnumSource(IFluidHandler.FluidAction.class)
	void drainCombinesOnlyExactIdentityAndHonorsSimulation(IFluidHandler.FluidAction action) {
		TankFluidHandler plain = tank();
		TankFluidHandler component = tank();
		TankFluidHandler secondPlain = tank();
		plain.fill(new FluidStack(Fluids.WATER, 300), EXECUTE);
		FluidStack special = new FluidStack(Fluids.WATER, 500);
		CompoundTag data = new CompoundTag();
		data.putString("identity", "special");
		special.setTag(data);
		component.fill(special, EXECUTE);
		secondPlain.fill(new FluidStack(Fluids.WATER, 400), EXECUTE);
		AtomicReference<List<IFluidHandler>> members = new AtomicReference<>(List.of(plain, component, secondPlain));
		ControllerFluidHandler controller = new ControllerFluidHandler(members::get);

		FluidStack drained = controller.drain(1000, action);

		assertEquals(700, drained.getAmount());
		assertTrue(new FluidStack(Fluids.WATER, 1).isFluidEqual(drained));
		assertEquals(action.execute() ? 0 : 300, plain.getFluidInTank(0).getAmount());
		assertEquals(action.execute() ? 0 : 400, secondPlain.getFluidInTank(0).getAmount());
		assertTrue(special.isFluidStackIdentical(component.getFluidInTank(0)));
	}

	@Test
	void drainByResourceUsesCurrentMembershipAndPreservesComponents() {
		TankFluidHandler component = tank();
		FluidStack special = new FluidStack(Fluids.WATER, 500);
		CompoundTag data = new CompoundTag();
		data.putString("identity", "special");
		special.setTag(data);
		component.fill(special, EXECUTE);
		AtomicReference<List<IFluidHandler>> members = new AtomicReference<>(List.of(tank(), component));
		ControllerFluidHandler controller = new ControllerFluidHandler(members::get);
		members.set(List.of(component));

		FluidStack exact = controller.drain(new FluidStack(special, 200), EXECUTE);

		assertTrue(special.isFluidEqual(exact));
		assertEquals(200, exact.getAmount());
		assertEquals(300, component.getFluidInTank(0).getAmount());
	}

	@Test
	void getTanksReflectsCurrentMembership() {
		AtomicReference<List<IFluidHandler>> members = new AtomicReference<>(List.of(tank(), tank()));
		ControllerFluidHandler controller = new ControllerFluidHandler(members::get);
		members.set(List.of(tank()));

		int tanks = controller.getTanks();

		assertEquals(1, tanks);
	}

	@Test
	void fillRejectsFluidAfterAllMembersAreRemoved() {
		AtomicReference<List<IFluidHandler>> members = new AtomicReference<>(List.of(tank()));
		ControllerFluidHandler controller = new ControllerFluidHandler(members::get);
		members.set(List.of());

		int filled = controller.fill(new FluidStack(Fluids.WATER, 100), EXECUTE);

		assertEquals(0, filled);
		assertEquals(0, controller.getTanks());
	}

	private static TankFluidHandler tank() {
		return new TankFluidHandler(() -> 1000, () -> 1000, () -> ItemStack.EMPTY, () -> false, TankFluidHandlerTest.memory(), (fluid, type) -> false, () -> {
		}, () -> {
		});
	}
}
