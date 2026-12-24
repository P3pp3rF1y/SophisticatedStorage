package net.p3pp3rf1y.sophisticatedstorage.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.ARGB;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.p3pp3rf1y.sophisticatedcore.client.gui.StorageScreenBase;
import net.p3pp3rf1y.sophisticatedcore.client.gui.utils.Dimension;
import net.p3pp3rf1y.sophisticatedcore.client.gui.utils.GuiHelper;
import net.p3pp3rf1y.sophisticatedcore.client.gui.utils.TextureBlitData;
import net.p3pp3rf1y.sophisticatedcore.client.gui.utils.UV;
import net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase;
import net.p3pp3rf1y.sophisticatedcore.upgrades.tank.TankInventoryControl;
import net.p3pp3rf1y.sophisticatedcore.util.FluidTooltipHelper;
import net.p3pp3rf1y.sophisticatedstorage.common.gui.ITankMenu;

import java.util.ArrayList;
import java.util.List;

public class TankScreen<T extends StorageContainerMenuBase<?> & ITankMenu> extends StorageScreenBase<T> {
	private static final int GAUGE_HEIGHT = 90;
	private static final TextureBlitData ARROW = new TextureBlitData(GuiHelper.GUI_CONTROLS, new UV(97, 216), new Dimension(15, 8));

	public TankScreen(T menu, Inventory inventory, Component title) {
		super(menu, inventory, title);
	}

	@Override
	protected String getStorageSettingsTabTooltip() {
		return "";
	}

	@Override
	protected int getStorageInventoryHeight(int rows) {
		return GAUGE_HEIGHT;
	}

	@Override
	protected void extractBg(GuiGraphicsExtractor graphics, float partialTick, int mouseX, int mouseY) {
		super.extractBg(graphics, partialTick, mouseX, mouseY);
		FluidStack fluid = menu.getFluid();
		int capacity = menu.getCapacity();
		int x = leftPos + SLOTS_X_OFFSET;
		int y = topPos + SLOTS_Y_OFFSET;
		TankInventoryControl.renderTank(graphics, x, y, GAUGE_HEIGHT, fluid, capacity, menu.getRememberedFluid());
		graphics.text(font, fluid.isEmpty() ? Component.translatable(StorageTranslationHelper.INSTANCE.translGui("tank.empty")) : fluid.getHoverName(), x + 24,
				y + 2, ARGB.opaque(0x404040), false);
		graphics.text(font,
				Component.translatable(StorageTranslationHelper.INSTANCE.translGui("tank." + (FluidTooltipHelper.isExperience(fluid) ? "xp_amount" : "amount")),
						FluidTooltipHelper.formatAmount(fluid, fluid.getAmount()), FluidTooltipHelper.formatAmount(fluid, capacity)),
				x + 24, y + 13, ARGB.opaque(0x404040), false);
		for (Slot slot : menu.getExtraSlots()) {
			GuiHelper.renderSlotsBackground(graphics, leftPos + slot.x - 1, topPos + slot.y - 1, 1, 1);
		}
		for (int column = 0; column < 2; column++) {
			Slot input = menu.getExtraSlots().get(column);
			GuiHelper.blit(graphics, leftPos + input.x, topPos + input.y + 20, ARROW);
		}
	}

	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
		if (isOverGauge(event.x(), event.y()) && menu.getCarried().getCount() <= 1) {
			menu.interactWithFluidContainer();
			return true;
		}
		return super.mouseReleased(event);
	}

	private boolean isOverGauge(double mouseX, double mouseY) {
		return mouseX >= leftPos + SLOTS_X_OFFSET && mouseX < leftPos + SLOTS_X_OFFSET + 18 && mouseY >= topPos + SLOTS_Y_OFFSET
				&& mouseY < topPos + SLOTS_Y_OFFSET + GAUGE_HEIGHT;
	}

	@Override
	protected void extractTooltip(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
		super.extractTooltip(graphics, mouseX, mouseY);
		if (isOverGauge(mouseX, mouseY)) {
			FluidStack fluid = menu.getFluid();
			List<Component> tooltip = new ArrayList<>();
			if (!fluid.isEmpty()) {
				tooltip.add(fluid.getHoverName());
			}
			tooltip.add(FluidTooltipHelper.getContentsTooltip(fluid, menu.getCapacity()));
			SimpleFluidContent remembered = menu.getRememberedFluid();
			if (!remembered.isEmpty()) {
				tooltip.add(Component.translatable(StorageTranslationHelper.INSTANCE.translGui("tank.memorized"), remembered.copy().getHoverName()));
			}
			graphics.setComponentTooltipForNextFrame(font, tooltip, mouseX, mouseY);
		}
	}
}
