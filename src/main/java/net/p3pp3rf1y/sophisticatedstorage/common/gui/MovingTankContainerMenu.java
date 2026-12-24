package net.p3pp3rf1y.sophisticatedstorage.common.gui;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.common.gui.ISyncedContainer;
import net.p3pp3rf1y.sophisticatedcore.common.gui.StorageContainerMenuBase;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ClientLinkedStorageContents;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.ILinkedStorageVirtualHost;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageStackData;
import net.p3pp3rf1y.sophisticatedcore.upgrades.UpgradeHandler;
import net.p3pp3rf1y.sophisticatedcore.upgrades.tank.TankUpgradeContainer;
import net.p3pp3rf1y.sophisticatedcore.util.NoopStorageWrapper;
import net.p3pp3rf1y.sophisticatedstorage.block.TankItemContents;
import net.p3pp3rf1y.sophisticatedstorage.block.TankItemStorageWrapper;
import net.p3pp3rf1y.sophisticatedstorage.block.TankStorageWrapper;
import net.p3pp3rf1y.sophisticatedstorage.network.StoragePacketHandler;
import net.p3pp3rf1y.sophisticatedstorage.network.TankMenuUpdateMessage;
import net.p3pp3rf1y.sophisticatedstorage.settings.FluidMemorySettingsCategory;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

public class MovingTankContainerMenu extends StorageContainerMenuBase<IStorageWrapper> implements ITankMenu, ISyncedContainer {
	private static final String CONTAINER_ACTION = "tankContainer";
	private final Entity entity;
	private final Supplier<ItemStack> stack;
	private final BooleanSupplier valid;
	private final Supplier<IStorageWrapper> wrapper;
	private final ItemStack openedStack;
	private ItemStack lastStack;
	private int amount;
	private int capacity;
	private int lastAmount = -1;
	private int lastCapacity = -1;
	private FluidStack rememberedFluid = FluidStack.EMPTY;

	public MovingTankContainerMenu(MenuType<?> type, int id, Player player, Entity entity, Supplier<IStorageWrapper> wrapper, Supplier<ItemStack> stack,
			BooleanSupplier valid) {
		this(type, id, player, entity, wrapper, stack, valid, List.of());
	}

	public MovingTankContainerMenu(MenuType<?> type, int id, Player player, Entity entity, Supplier<IStorageWrapper> wrapper, Supplier<ItemStack> stack,
			BooleanSupplier valid, List<Slot> extraSlots) {
		super(type, id, player, wrapper.get(), NoopStorageWrapper.INSTANCE, -1, false, createSlots(wrapper.get(), extraSlots));
		this.entity = entity;
		this.stack = stack;
		this.valid = valid;
		this.wrapper = wrapper;
		openedStack = stack.get().copy();
		lastStack = stack.get().copy();
	}

	private static List<Slot> createSlots(IStorageWrapper wrapper, List<Slot> extraSlots) {
		List<Slot> slots = new ArrayList<>(TankUpgradeContainer.createContainerSlots(((TankStorageWrapper) wrapper)::getContainerInventory));
		for (int index = 0; index < slots.size(); index++) {
			slots.get(index).x = 32 + index % 2 * 21;
			slots.get(index).y = 58 + index / 2 * 32;
		}
		slots.addAll(extraSlots);
		return slots;
	}

	private TankStorageWrapper tank() {
		return (TankStorageWrapper) storageWrapper;
	}

	@Override
	public Optional<Entity> getEntity() {
		return Optional.of(entity);
	}

	@Override
	public Optional<BlockPos> getBlockPosition() {
		return Optional.empty();
	}

	@Override
	public Optional<UUID> getLinkedStorageGroupId() {
		return Optional.ofNullable(LinkedStorageStackData.getEndpoint(stack.get())).map(LinkedStorageEndpointData::groupId);
	}

	@Override
	protected StorageUpgradeSlot instantiateUpgradeSlot(UpgradeHandler handler, int slot) {
		return new StorageUpgradeSlot(handler, slot);
	}

	@Override
	public boolean stillValid(Player player) {
		return entity.isAlive() && valid.getAsBoolean() && openedStack.getItem() == stack.get().getItem()
				&& Objects.equals(LinkedStorageStackData.getEndpoint(openedStack), LinkedStorageStackData.getEndpoint(stack.get()))
				&& (isClientSide() || wrapper.get() == storageWrapper);
	}

	@Override
	public FluidStack getFluid() {
		FluidStack fluid = tank().getTankFluidHandler().getFluidInTank(0).copy();
		if (isClientSide() && !fluid.isEmpty()) {
			fluid.setAmount(amount);
		}
		return fluid;
	}

	@Override
	public int getFluidAmount() {
		return isClientSide() ? amount : getFluid().getAmount();
	}

	@Override
	public int getCapacity() {
		return isClientSide() ? capacity : tank().getCapacity();
	}

	@Override
	public FluidStack getRememberedFluid() {
		return rememberedFluid.copy();
	}

	@Override
	public void setFluidData(int amount, int capacity, FluidStack rememberedFluid) {
		this.amount = amount;
		this.capacity = capacity;
		this.rememberedFluid = rememberedFluid.copy();
	}

	@Override
	public void interactWithFluidContainer() {
		if (isClientSide()) {
			sendToServer(data -> data.putString(ACTION_TAG, CONTAINER_ACTION));
		} else if (stillValid(player) && getCarried().getCount() <= 1) {
			tank().interactWithContainer(getCarried(), result -> {
				setCarried(result);
				if (player instanceof ServerPlayer serverPlayer) {
					serverPlayer.connection.send(new ClientboundContainerSetSlotPacket(-1, incrementStateId(), -1, result));
				}
			}, TankItemContents.flag(stack.get(), "locked", false));
		}
	}

	@Override
	public void handleMessage(CompoundTag data) {
		if (CONTAINER_ACTION.equals(data.getString(ACTION_TAG))) {
			interactWithFluidContainer();
		} else {
			super.handleMessage(data);
		}
	}

	@Override
	public void broadcastChanges() {
		super.broadcastChanges();
		if (player instanceof ServerPlayer serverPlayer) {
			int currentAmount = getFluidAmount();
			int currentCapacity = getCapacity();
			FluidStack currentMemory = tank().getSettingsHandler().getTypeCategory(FluidMemorySettingsCategory.class).getRemembered();
			if (currentAmount != lastAmount || currentCapacity != lastCapacity || !rememberedFluid.isFluidEqual(currentMemory)) {
				lastAmount = currentAmount;
				lastCapacity = currentCapacity;
				rememberedFluid = currentMemory;
				StoragePacketHandler.INSTANCE.sendToClient(serverPlayer, new TankMenuUpdateMessage(containerId, currentAmount, currentCapacity, currentMemory));
			}
		}
	}

	@Override
	public boolean detectSettingsChangeAndReload() {
		if (!isClientSide()) {
			return false;
		}
		boolean changed = getLinkedStorageGroupId().map(ClientLinkedStorageContents::removeUpdatedGroup).orElse(false);
		if (changed && storageWrapper instanceof ILinkedStorageVirtualHost host) {
			host.onLinkedStorageContentsChanged();
		}
		if (!ItemStack.isSameItemSameTags(lastStack, stack.get())) {
			lastStack = stack.get().copy();
			if (storageWrapper instanceof TankItemStorageWrapper itemWrapper && getLinkedStorageGroupId().isEmpty()) {
				itemWrapper.refreshContents(lastStack);
			}
			changed = true;
		}
		if (changed) {
			refreshAllSlots();
			onUpgradesChanged();
		}
		return changed;
	}

	@Override
	public void openSettings() {
	}

	@Override
	protected boolean storageItemHasChanged() {
		return false;
	}
}
