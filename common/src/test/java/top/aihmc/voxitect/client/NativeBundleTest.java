// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class NativeBundleTest {
    @Test
    void resolvesTheArchitectureOfTheRunningJvm() throws IOException {
        assertEquals("windows-x64", NativeBundle.target("Windows 11", "amd64", false));
        assertEquals("windows-arm64", NativeBundle.target("Windows 11", "aarch64", false));
        assertEquals("linux-x64", NativeBundle.target("Linux", "x86_64", false));
        assertEquals("linux-arm64", NativeBundle.target("Linux", "arm64", false));
        assertEquals("macos-arm64", NativeBundle.target("Mac OS X", "aarch64", false));
        assertEquals("macos-x64", NativeBundle.target("Darwin", "x86_64", false));
        assertEquals("android-arm64-v8a", NativeBundle.target("Linux", "aarch64", true));
        assertEquals("android-arm64-v8a", NativeBundle.target("Android", "arm64-v8a", false));
    }

    @Test
    void rejectsUnsupportedSystemsInsteadOfLoadingAnotherAbi() {
        assertThrows(IOException.class, () -> NativeBundle.target("Windows 10", "x86", false));
        assertThrows(IOException.class, () -> NativeBundle.target("Linux", "x86_64", true));
        assertThrows(IOException.class, () -> NativeBundle.target("Linux", "riscv64", false));
        assertThrows(IOException.class, () -> NativeBundle.target("FreeBSD", "amd64", false));
    }
}
