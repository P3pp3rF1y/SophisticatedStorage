package net.p3pp3rf1y.sophisticatedstorage.common.gui;

import net.minecraftforge.fluids.FluidStack;

public interface ITankMenu {
	FluidStack getFluid();

	int getFluidAmount();

	int getCapacity();

	FluidStack getRememberedFluid();

	void setFluidData(int amount, int capacity, FluidStack rememberedFluid);

	void interactWithFluidContainer();
}
