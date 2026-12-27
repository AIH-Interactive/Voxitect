// SPDX-License-Identifier: GPL-3.0-or-later
package top.aihmc.voxitect.client;

import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;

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

    private static String linux(String base, String mappings) throws IOException {
        return NativeBundle.linuxTarget(base, new BufferedReader(new StringReader(mappings)));
    }

    @Test
    void usesTheLibcMappedInTheJvmAndRejectsAmbiguousEvidence() throws IOException {
        assertEquals("linux-x64-glibc", linux("linux-x64", "r-xp /usr/lib64/libc.so.6\n"));
        assertEquals("linux-arm64-glibc", linux("linux-arm64", "r-xp /lib/ld-linux-aarch64.so.1"));
        assertEquals("linux-x64-musl", linux("linux-x64", "r-xp /lib/ld-musl-x86_64.so.1"));
        assertEquals("linux-arm64-musl", linux("linux-arm64", "r-xp /lib/libc.musl-aarch64.so.1 (deleted)"));
        assertThrows(IOException.class, () -> linux("linux-x64", "r-xp /lib/libc.so.6.backup"));
        assertThrows(IOException.class, () -> linux("linux-x64", "/lib/libc.so.6\n/lib/ld-musl-x86_64.so.1"));
    }

    @Test
    void rejectsUnsupportedSystemsInsteadOfLoadingAnotherAbi() {
        assertThrows(IOException.class, () -> NativeBundle.target("Windows 10", "x86", false));
        assertThrows(IOException.class, () -> NativeBundle.target("Linux", "x86_64", true));
        assertThrows(IOException.class, () -> NativeBundle.target("Linux", "riscv64", false));
        assertThrows(IOException.class, () -> NativeBundle.target("FreeBSD", "amd64", false));
    }
}
