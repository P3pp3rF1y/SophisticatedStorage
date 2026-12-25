package net.p3pp3rf1y.sophisticatedstorage.common.gui;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.SimpleFluidContent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.p3pp3rf1y.sophisticatedcore.common.gui.SlotSuppliedHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.tank.TankUpgradeContainer;
import net.p3pp3rf1y.sophisticatedcore.util.WorldHelper;
import net.p3pp3rf1y.sophisticatedstorage.block.TankBlockEntity;
import net.p3pp3rf1y.sophisticatedstorage.block.TankFluidHandler;
import net.p3pp3rf1y.sophisticatedstorage.block.TankStorageWrapper;
import net.p3pp3rf1y.sophisticatedstorage.init.ModBlocks;
import net.p3pp3rf1y.sophisticatedstorage.network.TankMenuUpdatePayload;
import net.p3pp3rf1y.sophisticatedstorage.settings.FluidMemorySettingsCategory;

import java.util.ArrayList;
import java.util.List;

public class TankContainerMenu extends StorageContainerMenu implements ITankMenu {
	private static final String CONTAINER_INTERACTION_ACTION = "tankContainer";
	private static final String CONTAINER_ID_TAG = "sourceContainerId";
	private int amount;
	private int capacity;
	private int lastSentAmount = -1;
	private int lastSentCapacity = -1;
	private SimpleFluidContent rememberedFluid = SimpleFluidContent.EMPTY;
	private UpgradeHandler boundUpgradeHandler;

	public TankContainerMenu(int id, Player player, BlockPos pos) {
		super(ModBlocks.TANK_CONTAINER_TYPE.get(), id, player, pos, false, createContainerSlots(player, pos));
		boundUpgradeHandler = getStorageWrapper().getUpgradeHandler();
	}

	private static List<Slot> createContainerSlots(Player player, BlockPos pos) {
		List<Slot> slots = new ArrayList<>();
		for (int index = 0; index < 4; index++) {
			int slot = index;
			SlotSuppliedHandler handler = new SlotSuppliedHandler(
					() -> WorldHelper.getBlockEntity(player.level(), pos, TankBlockEntity.class).orElseThrow().getStorageWrapper().getContainerInventory(),
					slot, 32 + index % 2 * 21, 58 + index / 2 * 32);
			if (index >= 2) {
				slots.add(new SlotSuppliedHandler(handler::getResourceHandler, slot, handler.x, handler.y) {
					@Override
					public boolean mayPlace(net.minecraft.world.item.ItemStack stack) {
						return false;
					}
				});
			} else {
				slots.add(handler.setBackground(
						index == 0 ? TankUpgradeContainer.EMPTY_TANK_INPUT_SLOT_BACKGROUND : TankUpgradeContainer.EMPTY_TANK_OUTPUT_SLOT_BACKGROUND));
			}
		}
		return slots;
	}

	public void interactWithFluidContainer() {
		if (isClientSide()) {
			sendToServer(data -> {
				data.putString(ACTION_TAG, CONTAINER_INTERACTION_ACTION);
				data.putInt(CONTAINER_ID_TAG, containerId);
			});
			return;
		}
		if (!stillValid(player) || getCarried().getCount() > 1) {
			return;
		}
		TankBlockEntity tank = (TankBlockEntity) getStorageBlockEntity();
		tank.getStorageWrapper().interactWithContainer(getCarried(), stack -> {
			setCarried(stack);
			if (player instanceof ServerPlayer serverPlayer) {
				serverPlayer.connection.send(new ClientboundContainerSetSlotPacket(-1, incrementStateId(), -1, stack));
			}
		}, tank.isLocked());
	}

	@Override
	public void handlePacket(CompoundTag data) {
		if (CONTAINER_INTERACTION_ACTION.equals(data.getStringOr(ACTION_TAG, ""))) {
			if (data.getInt(CONTAINER_ID_TAG).orElse(-1) == containerId) {
				interactWithFluidContainer();
			}
		} else {
			super.handlePacket(data);
		}
	}

	public FluidStack getFluid() {
		FluidStack fluid = ((TankBlockEntity) getStorageBlockEntity()).getStorageWrapper().getTankFluidHandler().getFluidInTank(0);
		return player.level().isClientSide() ? fluid.copyWithAmount(amount) : fluid;
	}

	@Override
	public int getFluidAmount() {
		return isClientSide() ? amount : getFluid().getAmount();
	}

	public int getCapacity() {
		return player.level().isClientSide() ? capacity : ((TankBlockEntity) getStorageBlockEntity()).getStorageWrapper().getCapacity();
	}

	@Override
	public SimpleFluidContent getRememberedFluid() {
		return rememberedFluid;
	}

	@Override
	public void setFluidData(int amount, int capacity, SimpleFluidContent rememberedFluid) {
		this.amount = amount;
		this.capacity = capacity;
		this.rememberedFluid = rememberedFluid;
	}

	@Override
	public void broadcastChanges() {
		super.broadcastChanges();
		if (player instanceof ServerPlayer serverPlayer) {
			TankStorageWrapper tank = ((TankBlockEntity) getStorageBlockEntity()).getStorageWrapper();
			TankFluidHandler handler = tank.getTankFluidHandler();
			int currentAmount = handler.getFluidInTank(0).getAmount();
			int currentCapacity = handler.getTankCapacity(0);
			SimpleFluidContent currentMemory = tank.getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class).getRemembered();
			if (lastSentAmount != currentAmount || lastSentCapacity != currentCapacity || !rememberedFluid.equals(currentMemory)) {
				lastSentAmount = currentAmount;
				lastSentCapacity = currentCapacity;
				rememberedFluid = currentMemory;
				PacketDistributor.sendToPlayer(serverPlayer, new TankMenuUpdatePayload(containerId, currentAmount, currentCapacity, currentMemory));
			}
		}
	}

	public static TankContainerMenu fromBuffer(int id, Inventory inventory, FriendlyByteBuf buffer) {
		return new TankContainerMenu(id, inventory.player, readMenuData(buffer, inventory.player));
	}

	@Override
	public boolean detectSettingsChangeAndReload() {
		boolean changed = super.detectSettingsChangeAndReload();
		UpgradeHandler current = getStorageWrapper().getUpgradeHandler();
		if (isClientSide() && current != boundUpgradeHandler) {
			boundUpgradeHandler = current;
			if (!changed) {
				refreshAllSlots();
				onUpgradesChanged();
			}
			return true;
		}
		return changed;
	}

	@Override
	public void openSettings() {
	}

	@Override
	public boolean stillValid(Player player) {
		return super.stillValid(player) && getStorageBlockEntity() instanceof TankBlockEntity tank && tank.isPrimary() && !tank.isPacked();
	}
}
