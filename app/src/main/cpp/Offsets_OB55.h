#pragma once
#include <cstdint>
#include <vector>

namespace OB55_Config {
    // Target Package: Free Fire Normal 1.132.1 (OB55)
    constexpr const char* TARGET_PACKAGE = "com.dts.freefireth";
    constexpr const char* TARGET_LIB     = "libil2cpp.so";

    struct PatchTarget {
        const char* id;
        const char* il2cppSymbol; // อ้างอิงจาก Class.h / Main.cpp
        uintptr_t rvaOffset;      // 0x0 = ยังไม่ดัมป์ RVA (Daemon จะข้ามเพื่อไม่ให้เกมเด้ง)
        std::vector<uint8_t> patchBytes;
    };

    // ARM64 Machine Code Reference:
    // MOV W0, #1; RET  -> { 0x20, 0x00, 0x80, 0x52, 0xC0, 0x03, 0x5F, 0xD6 }
    // MOV W0, #0; RET  -> { 0x00, 0x00, 0x80, 0x52, 0xC0, 0x03, 0x5F, 0xD6 }
    // MOV W0, #3; RET  -> { 0x60, 0x00, 0x80, 0x52, 0xC0, 0x03, 0x5F, 0xD6 }
    // FMOV S0, #0.0 (MOVI V0.2D, #0); RET -> { 0x00, 0xE4, 0x00, 0x6F, 0xC0, 0x03, 0x5F, 0xD6 }
    // MOVZ W0, #0x42C6, LSL #16 (99.0f); FMOV S0, W0; RET -> { 0xC0, 0x84, 0xA8, 0x52, 0x00, 0x00, 0x27, 0x1E, 0xC0, 0x03, 0x5F, 0xD6 }

    // ใส่ RVA จริงที่ได้จากการดัมป์ libil2cpp.so (1.132.1) ลงในช่อง rvaOffset
    inline PatchTarget PATCH_TABLE[] = {
        {
            "NO_RECOIL",
            "COW.GamePlay.HBIBDMMOOOK::KKGDHNJIOOC", // GetWeaponScatterRate -> return 0.0f
            0x0,
            { 0x00, 0xE4, 0x00, 0x6F, 0xC0, 0x03, 0x5F, 0xD6 }
        },
        {
            "FAST_RELOAD",
            "COW.GamePlay.HBIBDMMOOOK::BHDCJMIBBPC", // GetReloadSpeed -> return 99.0f
            0x0,
            { 0xC0, 0x84, 0xA8, 0x52, 0x00, 0x00, 0x27, 0x1E, 0xC0, 0x03, 0x5F, 0xD6 }
        },
        {
            "FAST_SWAP",
            "COW.GamePlay.Player::get_InSwapWeaponCD", // return false
            0x0,
            { 0x00, 0x00, 0x80, 0x52, 0xC0, 0x03, 0x5F, 0xD6 }
        },
        {
            "SPEED_JOYSTICK",
            "COW.GamePlay.Player::IsFoldWingGliding", // return true
            0x0,
            { 0x20, 0x00, 0x80, 0x52, 0xC0, 0x03, 0x5F, 0xD6 }
        },
        {
            "HIGH_FPS",
            "IsHighFPS120Open / IsHighFPS144Open", // return true
            0x0,
            { 0x20, 0x00, 0x80, 0x52, 0xC0, 0x03, 0x5F, 0xD6 }
        },
        {
            "RESET_GUEST",
            "COW.GameConfig::get_ResetGuest", // return true
            0x0,
            { 0x20, 0x00, 0x80, 0x52, 0xC0, 0x03, 0x5F, 0xD6 }
        },
        {
            "INDIA_LOGIN",
            "COW.GameFacade::ClientUsingVersion", // return 3
            0x0,
            { 0x60, 0x00, 0x80, 0x52, 0xC0, 0x03, 0x5F, 0xD6 }
        }
    };
}
