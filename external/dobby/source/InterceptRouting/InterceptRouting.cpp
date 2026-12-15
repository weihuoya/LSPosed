#include "dobby_internal.h"

#include "InterceptRouting/InterceptRouting.h"
#include "InterceptRouting/RoutingPlugin/RoutingPlugin.h"
#include "TrampolineBridge/ClosureTrampolineBridge/ClosureTrampoline.h"

using namespace zz;

InterceptRouting::~InterceptRouting() {
  for (auto *closure : closure_trampolines_)
    ClosureTrampoline::DestroyClosureTrampoline(closure);
  for (auto addr : owned_allocations_)
    MemoryAllocator::SharedAllocator()->releaseMemory(addr);
  if (relocated_ && relocated_->addr)
    MemoryAllocator::SharedAllocator()->releaseMemory(relocated_->addr);
  delete relocated_;
  delete origin_;
  delete trampoline_;
  delete trampoline_buffer_;
}

void InterceptRouting::OwnClosureTrampoline(ClosureTrampolineEntry *entry) {
  if (entry != nullptr)
    closure_trampolines_.push_back(entry);
}

void InterceptRouting::OwnAllocation(addr_t addr) {
  if (addr != 0)
    owned_allocations_.push_back(addr);
}

void log_hex_format(uint8_t *buffer, uint32_t buffer_size) {
  char output[1024] = {0};
  for (auto i = 0; i < buffer_size && i < sizeof(output); i++) {
    snprintf(output + strlen(output), 3, "%02x ", *((uint8_t *)buffer + i));
  }
  DLOG(0, "%s", output);
};

void InterceptRouting::Prepare() {
}

// generate relocated code
bool InterceptRouting::GenerateRelocatedCode() {
  if (trampoline_buffer_ == nullptr || trampoline_buffer_->GetBufferSize() == 0 ||
      trampoline_buffer_->GetBufferSize() > sizeof(entry_->origin_insns))
    return false;

  uint32_t tramp_size = GetTrampolineBuffer()->GetBufferSize();
  origin_ = new CodeMemBlock(entry_->patched_addr, tramp_size);
  relocated_ = new CodeMemBlock();

  auto buffer = (void *)entry_->patched_addr;
#if defined(TARGET_ARCH_ARM)
  if (entry_->thumb_mode) {
    buffer = (void *)((addr_t)buffer + 1);
  }
#endif
  GenRelocateCodeAndBranch(buffer, origin_, relocated_);
  if (relocated_->size == 0 || relocated_->addr == 0 || origin_->size > sizeof(entry_->origin_insns)) {
    ERROR_LOG("[insn relocate]] failed");
    return false;
  }

  // set the relocated instruction address
  entry_->relocated_addr = relocated_->addr;
  entry_->relocated_size = relocated_->size;

  // save original prologue
  memcpy((void *)entry_->origin_insns, (void *)origin_->addr, origin_->size);
  entry_->origin_insn_size = origin_->size;

  // log
  DLOG(0, "[insn relocate] origin %p - %d", origin_->addr, origin_->size);
  log_hex_format((uint8_t *)origin_->addr, origin_->size);

  DLOG(0, "[insn relocate] relocated %p - %d", relocated_->addr, relocated_->size);
  log_hex_format((uint8_t *)relocated_->addr, relocated_->size);

  return true;
}

bool InterceptRouting::GenerateTrampolineBuffer(addr_t src, addr_t dst) {
  // if near branch trampoline plugin enabled
  if (RoutingPluginManager::near_branch_trampoline) {
    auto plugin = static_cast<RoutingPluginInterface *>(RoutingPluginManager::near_branch_trampoline);
    if (!plugin->GenerateTrampolineBuffer(this, src, dst)) {
      DLOG(0, "Failed enable near branch trampoline plugin");
    }
  }

  if (GetTrampolineBuffer() == nullptr) {
    auto tramp_buffer = GenerateNormalTrampolineBuffer(src, dst, this);
    SetTrampolineBuffer(tramp_buffer);
  }
  return GetTrampolineBuffer() != nullptr && GetTrampolineBuffer()->GetBufferSize() > 0;
}

// active routing, patch origin instructions as trampoline
bool InterceptRouting::Active() {
  auto err = DobbyCodePatch((void *)entry_->patched_addr, trampoline_buffer_->GetBuffer(),
                            trampoline_buffer_->GetBufferSize());
  if (err != kMemoryOperationSuccess) {
    ERROR_LOG("[intercept routing] active failed");
    return false;
  }
  entry_->patched_size = trampoline_buffer_->GetBufferSize();
  DLOG(0, "[intercept routing] active");
  return true;
}

bool InterceptRouting::Commit() {
  return this->Active();
}

#if 0
int InterceptRouting::PredefinedTrampolineSize() {
#if __arm64__
  return 12;
#elif __arm__
  return 8;
#endif
}
#endif

InterceptEntry *InterceptRouting::GetInterceptEntry() {
  return entry_;
};
