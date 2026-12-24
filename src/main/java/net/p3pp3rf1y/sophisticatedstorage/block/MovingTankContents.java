package net.p3pp3rf1y.sophisticatedstorage.block;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fluids.FluidStack;
import net.p3pp3rf1y.sophisticatedcore.api.IStorageWrapper;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageEndpointData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageGroupManager;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageGroupsSavedData;
import net.p3pp3rf1y.sophisticatedcore.linkedstorage.LinkedStorageStackData;

import java.util.UUID;
import java.util.stream.IntStream;

public final class MovingTankContents {
	public static final String RENDER_TAG = "movingTank";
	public static final String RENDER_CAPACITY_TAG = "movingTankCapacity";

	private MovingTankContents() {
	}

	public static ItemStack snapshot(TankBlockEntity primary) {
		ItemStack snapshot = primary.createPackedStack();
		if (!primary.isLinkedStorage() || LinkedStorageStackData.isPrimaryEndpoint(snapshot)) {
			snapshotContents(snapshot, primary.getStorageWrapper());
		}
		return snapshot;
	}

	public static ItemStack snapshotContents(ItemStack snapshot, IStorageWrapper wrapper) {
		TankStorageWrapper tank = (TankStorageWrapper) wrapper;
		while (tank.isLinkedStorage()) {
			tank = (TankStorageWrapper) tank.getLinkedStorage().orElseThrow();
		}
		TankItemContents.write(snapshot, tank.saveCanonicalData(new CompoundTag()));
		return snapshot;
	}

	public static ItemStack slice(ItemStack snapshot, int firstSegment, int height) {
		int originalHeight = TankItemContents.height(snapshot);
		if (firstSegment < 0 || height < 1 || firstSegment + height > originalHeight) {
			throw new IllegalArgumentException("Tank slice is outside the original column");
		}
		if (firstSegment == 0 && height == originalHeight) {
			return snapshot.copy();
		}
		ItemStack localSnapshot = snapshot.copy();
		LinkedStorageStackData.clear(localSnapshot);
		TankItemStorageWrapper original = new TankItemStorageWrapper(localSnapshot);
		FluidStack fluid = original.getTankFluidHandler().getFluidInTank(0);
		int retainedAmount = Math.min(fluid.getAmount(), original.getCapacity());
		int amount = 0;
		boolean gaseous = !fluid.isEmpty() && fluid.getFluid().getFluidType().isLighterThanAir();
		for (int segment = firstSegment; segment < firstSegment + height; segment++) {
			amount += TankFluidPartition.split(originalHeight, segment, original.getCapacity(), retainedAmount, gaseous).dropped();
		}
		ItemStack result = snapshot.copy();
		TankItemContents.height(result, height);
		if (firstSegment != 0) {
			TankItemContents.clearContents(result);
			TankItemContents.clearFluidMemory(result);
			LinkedStorageStackData.clear(result);
			result.getOrCreateTag().putUUID(StorageWrapper.UUID_TAG, UUID.randomUUID());
		}
		ItemStack capacityStack = result.copy();
		LinkedStorageStackData.clear(capacityStack);
		int capacity = new TankItemStorageWrapper(capacityStack).getCapacity();
		CompoundTag contents = TankItemContents.read(result);
		FluidStack sliced = fluid.isEmpty() ? FluidStack.EMPTY : new FluidStack(fluid, Math.min(amount, capacity));
		contents.getCompound(StorageWrapper.CONTENTS_TAG).getCompound(TankStorageWrapper.FLUID_TAG).put(TankFluidHandler.FLUID_TAG,
				sliced.writeToNBT(new CompoundTag()));
		TankItemContents.write(result, contents);
		return result;
	}

	public static void commitLinkedSlice(ServerLevel level, ItemStack slice) {
		LinkedStorageEndpointData endpoint = LinkedStorageStackData.getEndpoint(slice);
		if (endpoint == null) {
			return;
		}
		LinkedStorageGroupManager manager = LinkedStorageGroupsSavedData.get(level).manager();
		if (manager.isPrimaryEndpoint(endpoint.groupId(), endpoint.endpointId())) {
			ItemStack localSlice = slice.copy();
			LinkedStorageStackData.clear(localSlice);
			manager.resolveVirtualHost(endpoint, false).filter(TankLinkedStorageHostWrapper.class::isInstance).map(TankLinkedStorageHostWrapper.class::cast)
					.ifPresent(host -> {
						FluidStack fluid = new TankItemStorageWrapper(localSlice).getTankFluidHandler().getFluidInTank(0);
						host.applyPartition(host.partitionContents(fluid, IntStream.range(0, host.getUpgradeHandler().getSlots())
								.mapToObj(slot -> host.getUpgradeHandler().getStackInSlot(slot).copy()).toList(), true));
					});
			TankItemLinkedStorageEndpointAdapter.synchronizePrimaryCarrier(level, slice);
		}
		TankItemContents.clearContents(slice);
		TankItemContents.clearFluidMemory(slice);
	}
}
