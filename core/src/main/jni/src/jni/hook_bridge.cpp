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

#include "hook_bridge.h"
#include "native_util.h"
#include "lsplant.hpp"
#include <parallel_hashmap/phmap.h>
#include <memory>
#include <shared_mutex>
#include <mutex>
#include <set>

using namespace lsplant;

namespace {
struct HookItem {
    std::multimap<jint, jobject, std::greater<>> legacy_callbacks;
    std::multimap<jint, jobject, std::greater<>> modern_callbacks;
private:
    std::atomic<jobject> backup {nullptr};
    static_assert(decltype(backup)::is_always_lock_free);
    inline static jobject FAILED = reinterpret_cast<jobject>(std::numeric_limits<uintptr_t>::max());
public:
    jobject GetBackup() {
        backup.wait(nullptr, std::memory_order::acquire);
        if (auto bk = backup.load(std::memory_order_relaxed); bk != FAILED) {
            return bk;
        } else {
            return nullptr;
        }
    }
    void SetBackup(jobject newBackup) {
        jobject null = nullptr;
        backup.compare_exchange_strong(null, newBackup ? newBackup : FAILED,
                                       std::memory_order_acq_rel, std::memory_order_relaxed);
        backup.notify_all();
    }
};

template <class K, class V, class Hash = phmap::priv::hash_default_hash<K>,
        class Eq = phmap::priv::hash_default_eq<K>,
        class Alloc = phmap::priv::Allocator<phmap::priv::Pair<const K, V>>, size_t N = 4>
using SharedHashMap = phmap::parallel_flat_hash_map<K, V, Hash, Eq, Alloc, N, std::shared_mutex>;

SharedHashMap<jmethodID, std::unique_ptr<HookItem>> hooked_methods;

struct WrapperMethods {
    jclass cls = nullptr;
    jmethodID box = nullptr;
    jmethodID unbox = nullptr;
};

jmethodID invoke = nullptr;
jclass class_object = nullptr;
jclass class_object_array = nullptr;
jclass class_illegal_argument = nullptr;
WrapperMethods w_int, w_double, w_long, w_float, w_short, w_byte, w_char, w_boolean;
}

namespace lspd {
LSP_DEF_NATIVE_METHOD(jboolean, HookBridge, hookMethod, jboolean useModernApi, jobject hookMethod,
                      jclass hooker, jint priority, jobject callback) {
    bool newHook = false;
#ifndef NDEBUG
    struct finally {
        std::chrono::steady_clock::time_point start = std::chrono::steady_clock::now();
        bool &newHook;
        ~finally() {
            auto finish = std::chrono::steady_clock::now();
            if (newHook) {
                LOGV("New hook took {}us",
                     std::chrono::duration_cast<std::chrono::microseconds>(finish - start).count());
            }
        }
    } finally {
        .newHook = newHook
    };
#endif
    auto target = env->FromReflectedMethod(hookMethod);
    HookItem * hook_item = nullptr;
    hooked_methods.lazy_emplace_l(target, [&hook_item](auto &it) {
        hook_item = it.second.get();
    }, [&hook_item, &target, &newHook](const auto &ctor) {
        auto ptr = std::make_unique<HookItem>();
        hook_item = ptr.get();
        ctor(target, std::move(ptr));
        newHook = true;
    });
    if (newHook) {
        auto init = env->GetMethodID(hooker, "<init>", "(Ljava/lang/reflect/Executable;)V");
        auto callback_method = env->ToReflectedMethod(hooker, env->GetMethodID(hooker, "callback",
                                                                               "([Ljava/lang/Object;)Ljava/lang/Object;"),
                                                      false);
        auto hooker_object = env->NewObject(hooker, init, hookMethod);
        hook_item->SetBackup(lsplant::Hook(env, hookMethod, hooker_object, callback_method));
        env->DeleteLocalRef(hooker_object);
    }
    jobject backup = hook_item->GetBackup();
    if (!backup) return JNI_FALSE;
    JNIMonitor monitor(env, backup);
    auto global_callback = env->NewGlobalRef(callback);
    if (!global_callback) return JNI_FALSE;
    if (useModernApi) {
        hook_item->modern_callbacks.emplace(priority, global_callback);
    } else {
        hook_item->legacy_callbacks.emplace(priority, global_callback);
    }
    return JNI_TRUE;
}

LSP_DEF_NATIVE_METHOD(jboolean, HookBridge, unhookMethod, jboolean useModernApi, jobject hookMethod, jobject callback) {
    auto target = env->FromReflectedMethod(hookMethod);
    HookItem * hook_item = nullptr;
    hooked_methods.if_contains(target, [&hook_item](const auto &it) {
        hook_item = it.second.get();
    });
    if (!hook_item) return JNI_FALSE;
    jobject backup = hook_item->GetBackup();
    if (!backup) return JNI_FALSE;
    JNIMonitor monitor(env, backup);
    auto &callbacks = useModernApi ? hook_item->modern_callbacks : hook_item->legacy_callbacks;
    for (auto i = callbacks.begin(); i != callbacks.end(); ++i) {
        if (env->IsSameObject(i->second, callback)) {
            env->DeleteGlobalRef(i->second);
            callbacks.erase(i);
            return JNI_TRUE;
        }
    }
    return JNI_FALSE;
}

LSP_DEF_NATIVE_METHOD(jboolean, HookBridge, deoptimizeMethod, jobject hookMethod,
                      jclass hooker, jint priority, jobject callback) {
    return lsplant::Deoptimize(env, hookMethod);
}

LSP_DEF_NATIVE_METHOD(jobject, HookBridge, invokeOriginalMethod, jobject hookMethod,
                      jobject thiz, jobjectArray args) {
    auto target = env->FromReflectedMethod(hookMethod);
    HookItem * hook_item = nullptr;
    hooked_methods.if_contains(target, [&hook_item](const auto &it) {
        hook_item = it.second.get();
    });
    jobject backup = hook_item ? hook_item->GetBackup() : nullptr;
    return env->CallObjectMethod(backup ? backup : hookMethod, invoke, thiz, args);
}

LSP_DEF_NATIVE_METHOD(jboolean, HookBridge, isHooked, jobject hookMethod) {
    auto target = env->FromReflectedMethod(hookMethod);
    jobject backup = nullptr;
    hooked_methods.if_contains(target, [&backup](const auto &it) {
        backup = it.second->GetBackup();
    });
    return backup ? JNI_TRUE : JNI_FALSE;
}

LSP_DEF_NATIVE_METHOD(jobject, HookBridge, allocateObject, jclass cls) {
    return env->AllocObject(cls);
}

LSP_DEF_NATIVE_METHOD(jobject, HookBridge, invokeSpecialMethod, jobject method, jcharArray shorty,
                      jclass cls, jobject thiz, jobjectArray args) {
    if (shorty == nullptr || env->GetArrayLength(shorty) < 1 || args == nullptr) {
        env->ThrowNew(class_illegal_argument, "invalid shorty or args");
        return nullptr;
    }
    auto target = env->FromReflectedMethod(method);
    auto param_len = env->GetArrayLength(shorty) - 1;
    if (env->GetArrayLength(args) != param_len) {
        env->ThrowNew(class_illegal_argument, "args.length != parameters.length");
        return nullptr;
    }
    if (thiz == nullptr) {
        env->ThrowNew(class_illegal_argument, "this == null");
        return nullptr;
    }
    std::vector<jvalue> a(param_len);
    auto *const shorty_char = env->GetCharArrayElements(shorty, nullptr);
    bool ok = true;
    for (jint i = 0; i != param_len; ++i) {
        jobject element;
        switch(shorty_char[i + 1]) {
            case 'I':
                a[i].i = env->CallIntMethod(element = env->GetObjectArrayElement(args, i), w_int.unbox);
                break;
            case 'D':
                a[i].d = env->CallDoubleMethod(element = env->GetObjectArrayElement(args, i), w_double.unbox);
                break;
            case 'J':
                a[i].j = env->CallLongMethod(element = env->GetObjectArrayElement(args, i), w_long.unbox);
                break;
            case 'F':
                a[i].f = env->CallFloatMethod(element = env->GetObjectArrayElement(args, i), w_float.unbox);
                break;
            case 'S':
                a[i].s = env->CallShortMethod(element = env->GetObjectArrayElement(args, i), w_short.unbox);
                break;
            case 'B':
                a[i].b = env->CallByteMethod(element = env->GetObjectArrayElement(args, i), w_byte.unbox);
                break;
            case 'C':
                a[i].c = env->CallCharMethod(element = env->GetObjectArrayElement(args, i), w_char.unbox);
                break;
            case 'Z':
                a[i].z = env->CallBooleanMethod(element = env->GetObjectArrayElement(args, i), w_boolean.unbox);
                break;
            default:
            case 'L':
                a[i].l = env->GetObjectArrayElement(args, i);
                element = nullptr;
                break;
        }
        if (element) env->DeleteLocalRef(element);
        if (env->ExceptionCheck()) {
            ok = false;
            break;
        }
    }
    jobject value = nullptr;
    if (ok) {
        switch(shorty_char[0]) {
            case 'I': {
                jint v = env->CallNonvirtualIntMethodA(thiz, cls, target, a.data());
                if (!env->ExceptionCheck()) value = env->CallStaticObjectMethod(w_int.cls, w_int.box, v);
                break;
            }
            case 'D': {
                jdouble v = env->CallNonvirtualDoubleMethodA(thiz, cls, target, a.data());
                if (!env->ExceptionCheck()) value = env->CallStaticObjectMethod(w_double.cls, w_double.box, v);
                break;
            }
            case 'J': {
                jlong v = env->CallNonvirtualLongMethodA(thiz, cls, target, a.data());
                if (!env->ExceptionCheck()) value = env->CallStaticObjectMethod(w_long.cls, w_long.box, v);
                break;
            }
            case 'F': {
                jfloat v = env->CallNonvirtualFloatMethodA(thiz, cls, target, a.data());
                if (!env->ExceptionCheck()) value = env->CallStaticObjectMethod(w_float.cls, w_float.box, v);
                break;
            }
            case 'S': {
                jshort v = env->CallNonvirtualShortMethodA(thiz, cls, target, a.data());
                if (!env->ExceptionCheck()) value = env->CallStaticObjectMethod(w_short.cls, w_short.box, v);
                break;
            }
            case 'B': {
                jbyte v = env->CallNonvirtualByteMethodA(thiz, cls, target, a.data());
                if (!env->ExceptionCheck()) value = env->CallStaticObjectMethod(w_byte.cls, w_byte.box, v);
                break;
            }
            case 'C': {
                jchar v = env->CallNonvirtualCharMethodA(thiz, cls, target, a.data());
                if (!env->ExceptionCheck()) value = env->CallStaticObjectMethod(w_char.cls, w_char.box, v);
                break;
            }
            case 'Z': {
                jboolean v = env->CallNonvirtualBooleanMethodA(thiz, cls, target, a.data());
                if (!env->ExceptionCheck()) value = env->CallStaticObjectMethod(w_boolean.cls, w_boolean.box, v);
                break;
            }
            case 'L':
                value = env->CallNonvirtualObjectMethodA(thiz, cls, target, a.data());
                break;
            default:
            case 'V':
                env->CallNonvirtualVoidMethodA(thiz, cls, target, a.data());
                break;
        }
    }
    env->ReleaseCharArrayElements(shorty, shorty_char, JNI_ABORT);
    return env->ExceptionCheck() ? nullptr : value;
}

LSP_DEF_NATIVE_METHOD(jboolean, HookBridge, instanceOf, jobject object, jclass expected_class) {
    return env->IsInstanceOf(object, expected_class);
}

LSP_DEF_NATIVE_METHOD(jboolean, HookBridge, setTrusted, jobject cookie) {
    return lsplant::MakeDexFileTrusted(env, cookie);
}

LSP_DEF_NATIVE_METHOD(jobjectArray, HookBridge, callbackSnapshot, jclass, jobject method) {
    auto target = env->FromReflectedMethod(method);
    HookItem *hook_item = nullptr;
    hooked_methods.if_contains(target, [&hook_item](const auto &it) {
        hook_item = it.second.get();
    });
    if (!hook_item) return nullptr;
    jobject backup = hook_item->GetBackup();
    if (!backup) return nullptr;
    JNIMonitor monitor(env, backup);

    auto res = env->NewObjectArray(2, class_object_array, nullptr);
    auto modern = env->NewObjectArray((jsize) hook_item->modern_callbacks.size(), class_object, nullptr);
    auto legacy = env->NewObjectArray((jsize) hook_item->legacy_callbacks.size(), class_object, nullptr);
    jsize i = 0;
    for (auto callback: hook_item->modern_callbacks) {
        env->SetObjectArrayElement(modern, i++, callback.second);
    }
    i = 0;
    for (auto callback: hook_item->legacy_callbacks) {
        env->SetObjectArrayElement(legacy, i++, callback.second);
    }
    env->SetObjectArrayElement(res, 0, modern);
    env->SetObjectArrayElement(res, 1, legacy);
    env->DeleteLocalRef(modern);
    env->DeleteLocalRef(legacy);
    return res;
}

static JNINativeMethod gMethods[] = {
    LSP_NATIVE_METHOD(HookBridge, hookMethod, "(ZLjava/lang/reflect/Executable;Ljava/lang/Class;ILjava/lang/Object;)Z"),
    LSP_NATIVE_METHOD(HookBridge, unhookMethod, "(ZLjava/lang/reflect/Executable;Ljava/lang/Object;)Z"),
    LSP_NATIVE_METHOD(HookBridge, deoptimizeMethod, "(Ljava/lang/reflect/Executable;)Z"),
    LSP_NATIVE_METHOD(HookBridge, invokeOriginalMethod, "(Ljava/lang/reflect/Executable;Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;"),
    LSP_NATIVE_METHOD(HookBridge, invokeSpecialMethod, "(Ljava/lang/reflect/Executable;[CLjava/lang/Class;Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;"),
    LSP_NATIVE_METHOD(HookBridge, allocateObject, "(Ljava/lang/Class;)Ljava/lang/Object;"),
    LSP_NATIVE_METHOD(HookBridge, isHooked, "(Ljava/lang/reflect/Executable;)Z"),
    LSP_NATIVE_METHOD(HookBridge, instanceOf, "(Ljava/lang/Object;Ljava/lang/Class;)Z"),
    LSP_NATIVE_METHOD(HookBridge, setTrusted, "(Ljava/lang/Object;)Z"),
    LSP_NATIVE_METHOD(HookBridge, callbackSnapshot, "(Ljava/lang/Class;Ljava/lang/reflect/Executable;)[[Ljava/lang/Object;"),
};

void RegisterHookBridge(JNIEnv *env) {
    auto globalClass = [env](const char *name) -> jclass {
        jclass local = env->FindClass(name);
        jclass global = local ? static_cast<jclass>(env->NewGlobalRef(local)) : nullptr;
        if (local) env->DeleteLocalRef(local);
        return global;
    };
    jclass method = env->FindClass("java/lang/reflect/Method");
    invoke = env->GetMethodID(
            method, "invoke",
            "(Ljava/lang/Object;[Ljava/lang/Object;)Ljava/lang/Object;");
    env->DeleteLocalRef(method);
    class_object = globalClass("java/lang/Object");
    class_object_array = globalClass("[Ljava/lang/Object;");
    class_illegal_argument = globalClass("java/lang/IllegalArgumentException");

    auto initWrapper = [env, globalClass](WrapperMethods &w, const char *name, const char *boxSig, const char *unboxName, const char *unboxSig) {
        w.cls = globalClass(name);
        w.box = env->GetStaticMethodID(w.cls, "valueOf", boxSig);
        w.unbox = env->GetMethodID(w.cls, unboxName, unboxSig);
    };
    initWrapper(w_int, "java/lang/Integer", "(I)Ljava/lang/Integer;", "intValue", "()I");
    initWrapper(w_double, "java/lang/Double", "(D)Ljava/lang/Double;", "doubleValue", "()D");
    initWrapper(w_long, "java/lang/Long", "(J)Ljava/lang/Long;", "longValue", "()J");
    initWrapper(w_float, "java/lang/Float", "(F)Ljava/lang/Float;", "floatValue", "()F");
    initWrapper(w_short, "java/lang/Short", "(S)Ljava/lang/Short;", "shortValue", "()S");
    initWrapper(w_byte, "java/lang/Byte", "(B)Ljava/lang/Byte;", "byteValue", "()B");
    initWrapper(w_char, "java/lang/Character", "(C)Ljava/lang/Character;", "charValue", "()C");
    initWrapper(w_boolean, "java/lang/Boolean", "(Z)Ljava/lang/Boolean;", "booleanValue", "()Z");
    REGISTER_LSP_NATIVE_METHODS(HookBridge);
}
} // namespace lspd
