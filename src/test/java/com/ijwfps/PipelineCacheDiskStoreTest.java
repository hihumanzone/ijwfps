package com.ijwfps;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.ijwfps.core.vulkan.PipelineCacheDiskStore;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PipelineCacheDiskStoreTest {
    @Test
    void validatesHardwareAndDriverHeadersStrictly(@TempDir Path tempDir) throws Exception {
        byte[] uuid = new byte[16];
        for (int i = 0; i < 16; i++) {
            uuid[i] = (byte) (i + 1);
        }
        var id = new PipelineCacheDiskStore.DeviceIdentity(0x10DE, 0x2684, 55186, uuid);
        byte[] payload = new byte[] {1, 2, 3, 4, 5, 6, 7, 8};

        assertTrue(PipelineCacheDiskStore.savePayload(tempDir, id, payload));
        assertArrayEquals(payload, PipelineCacheDiskStore.loadPayload(tempDir, id));

        // Wrong driver version rejects stale cache cleanly
        var newerDriver = new PipelineCacheDiskStore.DeviceIdentity(0x10DE, 0x2684, 55200, uuid);
        assertNull(PipelineCacheDiskStore.decodeAndValidatePayload(newerDriver, Files.readAllBytes(tempDir.resolve(id.fileName()))));

        // Corrupted payload rejects cleanly
        byte[] raw = Files.readAllBytes(tempDir.resolve(id.fileName()));
        raw[0] ^= 0x55;
        assertNull(PipelineCacheDiskStore.decodeAndValidatePayload(id, raw));
    }
}
