#include "dobby_internal.h"
#include "Interceptor.h"

namespace {
struct RetiredHook {
  InterceptEntry *entry;
  InterceptRouting *routing;
};

std::vector<RetiredHook> retired_hooks;
} // namespace

PUBLIC void DobbyReleaseRetiredHooks(void) {
  auto interceptor = Interceptor::SharedInstance();
  std::vector<RetiredHook> retired;
  {
    std::lock_guard<std::recursive_mutex> lock(interceptor->mutex());
    retired.swap(retired_hooks);
  }
  for (auto &hook : retired) {
    delete hook.routing;
    delete hook.entry;
  }
}

__attribute__((constructor)) static void ctor() {
  DLOG(-1, "================================");
  DLOG(-1, "Dobby");
  DLOG(-1, "================================");

  DLOG(-1, "dobby in debug log mode, disable with cmake flag \"-DDOBBY_DEBUG=OFF\"");
}

PUBLIC const char *DobbyGetVersion() {
  return __DOBBY_BUILD_VERSION__;
}

PUBLIC int DobbyDestroy(void *address) {
  if (address == nullptr)
    return RT_FAILED;
#if defined(TARGET_ARCH_ARM)
  if ((addr_t)address % 2) {
    address = (void *)((addr_t)address - 1);
  }
#endif
  auto interceptor = Interceptor::SharedInstance();
  std::lock_guard<std::recursive_mutex> lock(interceptor->mutex());
  auto entry = interceptor->find((addr_t)address);
  if (entry == nullptr)
    return RT_FAILED;

  uint8_t *buffer = entry->origin_insns;
  uint32_t buffer_size = entry->origin_insn_size;
  if (DobbyCodePatch(address, buffer, buffer_size) != kMemoryOperationSuccess)
    return RT_FAILED;

  interceptor->remove((addr_t)address);
  // Active callers may still execute the relocated prologue, closure trampolines
  // or instrumented route that reference the entry and routing. Keep them alive
  // until the caller explicitly confirms quiescence via DobbyReleaseRetiredHooks().
  retired_hooks.push_back({entry, entry->routing});
  return RT_SUCCESS;
}
