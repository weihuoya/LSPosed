#include "dobby_internal.h"

#include "Interceptor.h"
#include "InterceptRouting/InterceptRouting.h"
#include "InterceptRouting/Routing/InstructionInstrument/InstructionInstrumentRouting.h"

PUBLIC int DobbyInstrument(void *address, dobby_instrument_callback_t pre_handler) {
  if (!address || !pre_handler) {
    ERROR_LOG("address or pre_handler is 0x0.\n");
    return RS_FAILED;
  }

#if defined(__APPLE__) && defined(__arm64__)
#if __has_feature(ptrauth_calls)
  address = ptrauth_strip(address, ptrauth_key_asia);
#endif
#endif

#if defined(ANDROID)
  void *page_align_address = (void *)ALIGN_FLOOR(address, OSMemory::PageSize());
  if (!OSMemory::SetPermission(page_align_address, OSMemory::PageSize(), kReadExecute)) {
    return RS_FAILED;
  }
#endif

  DLOG(0, "\n\n----- [DobbyInstrument:%p] -----", address);

  auto interceptor = Interceptor::SharedInstance();
  std::lock_guard<std::recursive_mutex> lock(interceptor->mutex());

  auto entry = interceptor->find((addr_t)address);
  if (entry) {
    ERROR_LOG("%s already been instrumented.", address);
    return RS_FAILED;
  }

  entry = new InterceptEntry(kInstructionInstrument, (addr_t)address);

  auto routing = new InstructionInstrumentRouting(entry, pre_handler, nullptr);
  routing->Prepare();
  if (!routing->DispatchRouting() || !routing->Commit()) {
    if (entry->origin_insn_size > 0)
      DobbyCodePatch(address, entry->origin_insns, entry->origin_insn_size);
    delete routing;
    delete entry;
    return RS_FAILED;
  }

  interceptor->add(entry);

  return RS_SUCCESS;
}
