package net.p3pp3rf1y.sophisticatedstorage.common.gui;

import net.minecraftforge.fluids.FluidStack;

public interface ITankMenu {
	FluidStack getFluid();

	int getCapacity();

	void setFluidData(int amount, int capacity);

	void interactWithFluidContainer();
}
