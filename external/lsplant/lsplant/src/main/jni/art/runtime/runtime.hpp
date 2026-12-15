/*
 * This file is part of LSPosed.
 *
 * LSPosed is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * LSPosed is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with LSPosed.  If not, see <https://www.gnu.org/licenses/>.
 *
 * Copyright (C) 2022 LSPosed Contributors
 */

#pragma once

#include <array>
#include <cstdint>
#include <cstring>

#include "art/runtime/thread_list.hpp"
#include "common.hpp"
#include "utils/hook_helper.hpp"

namespace lsplant::art {

class Runtime {
public:
    enum class RuntimeDebugState {
        // This doesn't support any debug features / method tracing. This is the expected state
        // usually.
        kNonJavaDebuggable,
        // This supports method tracing and a restricted set of debug features (for ex: redefinition
        // isn't supported). We transition to this state when method tracing has started or when the
        // debugger was attached and transition back to NonDebuggable once the tracing has stopped /
        // the debugger agent has detached..
        kJavaDebuggable,
        // The runtime was started as a debuggable runtime. This allows us to support the extended
        // set
        // of debug features (for ex: redefinition). We never transition out of this state.
        kJavaDebuggableAtInit
    };

private:
    inline static Runtime *instance_;

    CREATE_MEM_FUNC_SYMBOL_ENTRY(void, SetJavaDebuggable, void *thiz, bool value) {
        SetJavaDebuggableSym(thiz, value);
    }

    CREATE_MEM_FUNC_SYMBOL_ENTRY(void, SetRuntimeDebugState, void *thiz, RuntimeDebugState value) {
        SetRuntimeDebugStateSym(thiz, value);
    }

    inline static size_t debug_state_offset = 0U;

    template <typename T>
    static T LoadWord(const void *ptr) {
        T value;
        std::memcpy(&value, ptr, sizeof(value));
        return value;
    }

    static bool IsValidDebugState(RuntimeDebugState state) {
        return state == RuntimeDebugState::kNonJavaDebuggable ||
               state == RuntimeDebugState::kJavaDebuggable ||
               state == RuntimeDebugState::kJavaDebuggableAtInit;
    }

    static bool DeriveDebugStateOffsetFromSetter(void *symbol, size_t &offset) {
        if (!symbol) return false;

        constexpr size_t kMaxInstructions = 32;
        const auto *code = reinterpret_cast<const uint8_t *>(symbol);
        size_t match_count = 0;
        size_t matched_offset = 0;

        if constexpr (GetArch() == Arch::kArm64) {
            for (size_t i = 0; i < kMaxInstructions; ++i) {
                const auto inst = LoadWord<uint32_t>(code + i * sizeof(uint32_t));
                const auto rn = (inst >> 5) & 0x1FU;
                const auto rt = inst & 0x1FU;
                if (rn == 0 && rt == 1) {
                    size_t candidate = 0;
                    if ((inst & 0xFFC00000U) == 0xB9000000U) {
                        candidate = static_cast<size_t>((inst >> 10) & 0xFFFU) * 4U;
                    } else if ((inst & 0xFFE00C00U) == 0xB8000000U) {
                        int32_t imm = static_cast<int32_t>((inst >> 12) & 0x1FFU);
                        if (imm & 0x100) imm |= ~0x1FF;
                        if (imm > 0) candidate = static_cast<size_t>(imm);
                    }
                    if (candidate > 0) {
                        ++match_count;
                        matched_offset = candidate;
                        if (match_count > 1) return false;
                    }
                }
                if (inst == 0xD65F03C0U) break;
            }
        } else if constexpr (GetArch() == Arch::kArm) {
            for (size_t i = 0; i < kMaxInstructions; ++i) {
                const auto inst = LoadWord<uint32_t>(code + i * sizeof(uint32_t));
                if ((inst & 0xFFF00000U) == 0xE5800000U && ((inst >> 16) & 0xFU) == 0 &&
                    ((inst >> 12) & 0xFU) == 1) {
                    const size_t candidate = inst & 0xFFFU;
                    if (candidate > 0) {
                        ++match_count;
                        matched_offset = candidate;
                        if (match_count > 1) return false;
                    }
                }
                if (inst == 0xE12FFF1EU) break;
            }
        } else if constexpr (GetArch() == Arch::kX86_64) {
            bool has_rex = false;
            for (size_t i = 0; i < kMaxInstructions * 4; ++i) {
                const uint8_t byte = code[i];
                if (byte >= 0x40 && byte <= 0x4F) {
                    has_rex = true;
                    continue;
                }
                if (byte == 0x89 && !has_rex && i + 1 < kMaxInstructions * 4) {
                    const uint8_t modrm = code[i + 1];
                    const unsigned mod = modrm >> 6;
                    const unsigned reg = (modrm >> 3) & 7U;
                    const unsigned rm = modrm & 7U;
                    if (reg == 6 && rm == 7) {
                        int64_t candidate = -1;
                        if (mod == 0) {
                            candidate = 0;
                        } else if (mod == 1 && i + 2 < kMaxInstructions * 4) {
                            candidate = static_cast<int8_t>(code[i + 2]);
                        } else if (mod == 2 && i + 5 < kMaxInstructions * 4) {
                            int32_t disp;
                            std::memcpy(&disp, code + i + 2, sizeof(disp));
                            candidate = disp;
                        }
                        if (candidate > 0) {
                            ++match_count;
                            matched_offset = static_cast<size_t>(candidate);
                            if (match_count > 1) return false;
                        }
                    }
                }
                has_rex = false;
                if (byte == 0xC3) break;
            }
        } else if constexpr (GetArch() == Arch::kRiscv64) {
            for (size_t i = 0; i < kMaxInstructions; ++i) {
                const auto inst = LoadWord<uint32_t>(code + i * sizeof(uint32_t));
                if ((inst & 0x7FU) == 0x23U && ((inst >> 12) & 0x7U) == 2U &&
                    ((inst >> 15) & 0x1FU) == 10U && ((inst >> 20) & 0x1FU) == 11U) {
                    uint32_t imm = ((inst >> 25) << 5) | ((inst >> 7) & 0x1FU);
                    if (imm & 0x800U) imm |= ~0xFFFU;
                    const auto candidate = static_cast<int32_t>(imm);
                    if (candidate > 0) {
                        ++match_count;
                        matched_offset = static_cast<size_t>(candidate);
                        if (match_count > 1) return false;
                    }
                }
                if (inst == 0x00008067U) break;
            }
        }

        if (match_count != 1 || matched_offset == 0 ||
            matched_offset % alignof(RuntimeDebugState) != 0) {
            return false;
        }
        offset = matched_offset;
        return true;
    }

    static bool ProbeDebugStateOffset(const HookHandler &handler, size_t &offset) {
        if (!thread_list::ScopedSuspendAll::Init(handler)) {
            LOGE("failed to initialize thread suspension for debug_state probe");
            return false;
        }
        thread_list::ScopedSuspendAll suspend("LSPlant Runtime Probe", false);

        static constexpr size_t kProbeSize = 4096;
        auto probe = [](RuntimeDebugState probe_state, size_t &found_offset,
                        RuntimeDebugState &original_state) {
            std::array<uint8_t, kProbeSize> before;
            std::memcpy(before.data(), instance_, before.size());
            SetRuntimeDebugState(instance_, probe_state);

            auto restore_changed_words = [&before]() {
                for (size_t i = 0; i + sizeof(uint32_t) <= before.size(); i += sizeof(uint32_t)) {
                    uint32_t old_word;
                    uint32_t current_word;
                    std::memcpy(&old_word, before.data() + i, sizeof(old_word));
                    std::memcpy(&current_word, reinterpret_cast<const uint8_t *>(instance_) + i,
                                sizeof(current_word));
                    if (old_word == current_word) continue;
                    std::memcpy(reinterpret_cast<uint8_t *>(instance_) + i, &old_word,
                                sizeof(old_word));
                }
            };

            bool matched = false;
            bool ambiguous = false;
            size_t matched_offset = 0;
            RuntimeDebugState matched_old_state = RuntimeDebugState::kNonJavaDebuggable;

            for (size_t i = 0; i + sizeof(RuntimeDebugState) <= before.size(); i += 4) {
                RuntimeDebugState old_value;
                RuntimeDebugState new_value;
                std::memcpy(&old_value, before.data() + i, sizeof(old_value));
                std::memcpy(&new_value, reinterpret_cast<const uint8_t *>(instance_) + i,
                            sizeof(new_value));
                if (old_value == new_value) continue;
                if (matched || new_value != probe_state || !IsValidDebugState(old_value)) {
                    ambiguous = true;
                    break;
                }
                matched = true;
                matched_offset = i;
                matched_old_state = old_value;
            }

            if (!ambiguous && matched) {
                found_offset = matched_offset;
                original_state = matched_old_state;
                SetRuntimeDebugState(instance_, original_state);
                const auto restored = *reinterpret_cast<const volatile RuntimeDebugState *>(
                    reinterpret_cast<const uint8_t *>(instance_) + matched_offset);
                if (restored == original_state) {
                    return true;
                }
            }
            restore_changed_words();
            return false;
        };

        RuntimeDebugState original_state;
        if (!probe(RuntimeDebugState::kJavaDebuggable, offset, original_state) &&
            !probe(RuntimeDebugState::kNonJavaDebuggable, offset, original_state)) {
            LOGE("failed to find debug_state");
            return false;
        }
        if (offset == 0 || offset % alignof(RuntimeDebugState) != 0) {
            LOGE("invalid debug_state offset");
            return false;
        }
        return true;
    }

public:
    inline static Runtime *Current() { return instance_; }

    void SetJavaDebuggable(RuntimeDebugState value) {
        if (SetJavaDebuggableSym) {
            SetJavaDebuggable(this, value != RuntimeDebugState::kNonJavaDebuggable);
        } else if (debug_state_offset > 0) {
            *reinterpret_cast<RuntimeDebugState *>(reinterpret_cast<uintptr_t>(instance_) +
                                                   debug_state_offset) = value;
        }
    }

    static bool Init(const HookHandler &handler) {
        int sdk_int = GetAndroidApiLevel();
        if (void **instance; !RETRIEVE_FIELD_SYMBOL(instance, "_ZN3art7Runtime9instance_E")) {
            return false;
        } else if (instance_ = reinterpret_cast<Runtime *>(*instance); !instance_) {
            return false;
        }
        LOGD("runtime instance = %p", instance_);
        if (sdk_int >= __ANDROID_API_O__) {
            if (!RETRIEVE_MEM_FUNC_SYMBOL(SetJavaDebuggable,
                                          "_ZN3art7Runtime17SetJavaDebuggableEb") &&
                !RETRIEVE_MEM_FUNC_SYMBOL(
                    SetRuntimeDebugState,
                    "_ZN3art7Runtime20SetRuntimeDebugStateENS0_17RuntimeDebugStateE")) {
                return false;
            }
        }
        if (SetRuntimeDebugStateSym) {
            static constexpr auto kSetRuntimeDebugStateSymbol =
                "_ZN3art7Runtime20SetRuntimeDebugStateENS0_17RuntimeDebugStateE";
            size_t offset = 0;
            if (DeriveDebugStateOffsetFromSetter(Dlsym(handler, kSetRuntimeDebugStateSymbol),
                                                 offset)) {
                debug_state_offset = offset;
            } else if (!ProbeDebugStateOffset(handler, offset)) {
                return false;
            } else {
                debug_state_offset = offset;
            }
            if (debug_state_offset == 0 ||
                debug_state_offset % alignof(RuntimeDebugState) != 0) {
                LOGE("invalid debug_state offset");
                return false;
            }
            LOGD("found debug_state at offset %zu", debug_state_offset);
        }
        return true;
    }
};
}  // namespace lsplant::art
