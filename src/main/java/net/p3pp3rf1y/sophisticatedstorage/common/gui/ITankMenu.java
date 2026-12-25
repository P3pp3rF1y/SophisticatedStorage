package net.p3pp3rf1y.sophisticatedstorage.common.gui;

import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;

public interface ITankMenu {
	FluidStack getFluid();

	int getFluidAmount();

	int getCapacity();

	SimpleFluidContent getRememberedFluid();

	void setFluidData(int amount, int capacity, SimpleFluidContent rememberedFluid);

	void interactWithFluidContainer();
}
