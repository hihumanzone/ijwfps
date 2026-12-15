package com.ijwfps.core.vulkan;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import org.lwjgl.vulkan.VK10;
import org.lwjgl.vulkan.VkDevice;
import org.lwjgl.vulkan.VkPhysicalDeviceProperties;
import org.lwjgl.vulkan.VkPipelineCacheCreateInfo;
import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.MemoryUtil;

/**
 * Persists Vulkan {@code VkPipelineCache} blobs on disk keyed and validated by GPU vendor, device ID,
 * driver version, and Vulkan pipelineCacheUUID so repeat startups skip SPIR-V / shader pipeline recompilation.
 */
public final class PipelineCacheDiskStore {
    private static final long MAGIC = 0x494A574650535043L; // "IJWFPSPC"
    private static final int FORMAT_VERSION = 1;
    private static final int HEADER_BYTES = 40; // 8 magic + 4 vendor + 4 device + 4 driver + 4 version + 16 uuid
    private static final int MAX_CACHE_BYTES = 64 * 1024 * 1024;

    private PipelineCacheDiskStore() {}

    public record DeviceIdentity(int vendorId, int deviceId, int driverVersion, byte[] pipelineCacheUuid) {
        public DeviceIdentity {
            if (pipelineCacheUuid == null || pipelineCacheUuid.length != 16) {
                throw new IllegalArgumentException("pipelineCacheUuid must be 16 bytes");
            }
            pipelineCacheUuid = pipelineCacheUuid.clone();
        }

        public static DeviceIdentity fromPhysicalDevice(VkPhysicalDeviceProperties props) {
            ByteBuffer uuidBuf = props.pipelineCacheUUID();
            byte[] uuid = new byte[16];
            for (int i = 0; i < 16; i++) {
                uuid[i] = uuidBuf.get(i);
            }
            return new DeviceIdentity(props.vendorID(), props.deviceID(), props.driverVersion(), uuid);
        }

        public String fileName() {
            StringBuilder sb = new StringBuilder(48);
            sb.append(Integer.toHexString(this.vendorId))
                    .append('-')
                    .append(Integer.toHexString(this.deviceId))
                    .append('-');
            for (byte b : this.pipelineCacheUuid) {
                int v = b & 0xFF;
                if (v < 0x10) {
                    sb.append('0');
                }
                sb.append(Integer.toHexString(v));
            }
            sb.append(".bin");
            return sb.toString();
        }
    }

    public static byte[] encodeWithHeader(DeviceIdentity id, byte[] payload) {
        int payloadLen = payload != null ? payload.length : 0;
        byte[] out = new byte[HEADER_BYTES + payloadLen];
        ByteBuffer buf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN);
        buf.putLong(MAGIC);
        buf.putInt(id.vendorId());
        buf.putInt(id.deviceId());
        buf.putInt(id.driverVersion());
        buf.putInt(FORMAT_VERSION);
        buf.put(id.pipelineCacheUuid());
        if (payloadLen > 0) {
            buf.put(payload);
        }
        return out;
    }

    public static byte[] decodeAndValidatePayload(DeviceIdentity expected, byte[] raw) {
        if (raw == null || raw.length <= HEADER_BYTES || raw.length > MAX_CACHE_BYTES + HEADER_BYTES) {
            return null;
        }
        ByteBuffer buf = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN);
        if (buf.getLong() != MAGIC) {
            return null;
        }
        int vendorId = buf.getInt();
        int deviceId = buf.getInt();
        int driverVersion = buf.getInt();
        int version = buf.getInt();
        if (version != FORMAT_VERSION
                || vendorId != expected.vendorId()
                || deviceId != expected.deviceId()
                || driverVersion != expected.driverVersion()) {
            return null;
        }
        byte[] uuid = new byte[16];
        buf.get(uuid);
        if (!Arrays.equals(uuid, expected.pipelineCacheUuid())) {
            return null;
        }
        byte[] payload = new byte[raw.length - HEADER_BYTES];
        buf.get(payload);
        return payload;
    }

    public static byte[] loadPayload(Path cacheDir, DeviceIdentity id) {
        if (cacheDir == null || id == null) {
            return null;
        }
        Path file = cacheDir.resolve(id.fileName());
        if (!Files.isRegularFile(file)) {
            return null;
        }
        try {
            byte[] raw = Files.readAllBytes(file);
            return decodeAndValidatePayload(id, raw);
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean savePayload(Path cacheDir, DeviceIdentity id, byte[] payload) {
        if (cacheDir == null || id == null || payload == null || payload.length == 0 || payload.length > MAX_CACHE_BYTES) {
            return false;
        }
        try {
            Files.createDirectories(cacheDir);
            Path target = cacheDir.resolve(id.fileName());
            Path tmp = cacheDir.resolve(id.fileName() + ".tmp");
            byte[] encoded = encodeWithHeader(id, payload);
            Files.write(tmp, encoded);
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (Exception ignored) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Reads pipeline cache bytes from Vulkan and writes them atomically to disk.
     */
    public static boolean saveVkPipelineCache(VkDevice vkDevice, long pipelineCache, Path cacheDir, DeviceIdentity id) {
        if (vkDevice == null || pipelineCache == 0L || id == null) {
            return false;
        }
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var pSize = stack.callocPointer(1);
            int rc = VK10.vkGetPipelineCacheData(vkDevice, pipelineCache, pSize, null);
            if (rc != VK10.VK_SUCCESS) {
                return false;
            }
            long sizeLong = pSize.get(0);
            if (sizeLong <= 0L || sizeLong > MAX_CACHE_BYTES) {
                return false;
            }
            int size = (int) sizeLong;
            ByteBuffer nativeBuf = MemoryUtil.memAlloc(size);
            try {
                pSize.put(0, sizeLong);
                rc = VK10.vkGetPipelineCacheData(vkDevice, pipelineCache, pSize, nativeBuf);
                if (rc != VK10.VK_SUCCESS && rc != VK10.VK_INCOMPLETE) {
                    return false;
                }
                int written = (int) Math.min(size, pSize.get(0));
                if (written <= 0) {
                    return false;
                }
                byte[] bytes = new byte[written];
                nativeBuf.position(0);
                nativeBuf.get(bytes);
                return savePayload(cacheDir, id, bytes);
            } finally {
                MemoryUtil.memFree(nativeBuf);
            }
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Creates a {@code VkPipelineCache} seeded with {@code initialData} if present, falling back to an empty
     * cache if the driver rejects stale data.
     */
    public static long createVkPipelineCache(VkDevice vkDevice, byte[] initialData) {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            var pCache = stack.callocLong(1);
            if (initialData != null && initialData.length > 0) {
                ByteBuffer dataBuf = MemoryUtil.memAlloc(initialData.length);
                try {
                    dataBuf.put(initialData).flip();
                    VkPipelineCacheCreateInfo info = VkPipelineCacheCreateInfo.calloc(stack)
                            .sType$Default()
                            .pInitialData(dataBuf);
                    int rc = VK10.vkCreatePipelineCache(vkDevice, info, null, pCache);
                    if (rc == VK10.VK_SUCCESS && pCache.get(0) != 0L) {
                        return pCache.get(0);
                    }
                } finally {
                    MemoryUtil.memFree(dataBuf);
                }
            }
            VkPipelineCacheCreateInfo emptyInfo = VkPipelineCacheCreateInfo.calloc(stack).sType$Default();
            int rc = VK10.vkCreatePipelineCache(vkDevice, emptyInfo, null, pCache);
            return rc == VK10.VK_SUCCESS ? pCache.get(0) : 0L;
        } catch (Throwable ignored) {
            return 0L;
        }
    }
}
