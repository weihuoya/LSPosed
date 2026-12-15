#include "dobby_internal.h"

#include "Interceptor.h"
#include "InterceptRouting/Routing/FunctionInlineHook/FunctionInlineHookRouting.h"

PUBLIC int DobbyHook(void *address, dobby_dummy_func_t replace_func, dobby_dummy_func_t *origin_func) {
  if (origin_func)
    *origin_func = nullptr;
  if (!address || !replace_func) {
    ERROR_LOG("function address or replacement is 0x0");
    return RS_FAILED;
  }

#if defined(__APPLE__) && defined(__arm64__)
#if __has_feature(ptrauth_calls)
  address = ptrauth_strip(address, ptrauth_key_asia);
  replace_func = ptrauth_strip(replace_func, ptrauth_key_asia);
#endif
#endif

#if defined(ANDROID)
  void *page_align_address = (void *)ALIGN_FLOOR(address, OSMemory::PageSize());
  if (!OSMemory::SetPermission(page_align_address, OSMemory::PageSize(), kReadExecute)) {
    return RS_FAILED;
  }
#endif

  DLOG(0, "----- [DobbyHook:%p] -----", address);

  auto interceptor = Interceptor::SharedInstance();
  std::lock_guard<std::recursive_mutex> lock(interceptor->mutex());

  // check if already register
  auto entry = interceptor->find((addr_t)address);
  if (entry) {
    ERROR_LOG("%p already been hooked.", address);
    return RS_FAILED;
  }

  entry = new InterceptEntry(kFunctionInlineHook, (addr_t)address);

  auto *routing = new FunctionInlineHookRouting(entry, replace_func);
  routing->Prepare();
  if (!routing->DispatchRouting()) {
    delete routing;
    delete entry;
    return RS_FAILED;
  }

  if (!routing->Commit()) {
    if (entry->origin_insn_size > 0)
      DobbyCodePatch(address, entry->origin_insns, entry->origin_insn_size);
    delete routing;
    delete entry;
    return RS_FAILED;
  }

  // set origin func entry with as relocated instructions
  if (origin_func) {
    *origin_func = (dobby_dummy_func_t)entry->relocated_addr;
  }

  interceptor->add(entry);

  return RS_SUCCESS;
}
