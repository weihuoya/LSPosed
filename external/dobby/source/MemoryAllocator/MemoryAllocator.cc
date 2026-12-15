#include "dobby_internal.h"

#include "PlatformUnifiedInterface/MemoryAllocator.h"

#include <algorithm>

MemoryArena::~MemoryArena() {
  for (auto *block : memory_blocks)
    delete block;
  for (auto *block : free_blocks)
    delete block;
}

MemBlock *MemoryArena::allocMemBlockAt(size_t size, addr_t addr) {
  if (size == 0 || addr != cursor_addr || end - cursor_addr < size)
    return nullptr;

  auto result = new MemBlock(cursor_addr, size);
  cursor_addr += size;
  memory_blocks.push_back(result);
  return result;
}

MemBlock *MemoryArena::allocMemBlock(size_t size) {
  if (size == 0)
    return nullptr;

  size_t best = free_blocks.size();
  for (size_t i = 0; i < free_blocks.size(); ++i) {
    if (free_blocks[i]->size >= size &&
        (best == free_blocks.size() || free_blocks[i]->size < free_blocks[best]->size)) {
      best = i;
    }
  }

  if (best != free_blocks.size()) {
    auto *free_block = free_blocks[best];
    const auto block_addr = free_block->addr;
    if (free_block->size == size) {
      free_blocks.erase(free_blocks.begin() + best);
      delete free_block;
    } else {
      free_block->reset(block_addr + size, free_block->size - size);
    }
    auto *result = new MemBlock(block_addr, size);
    memory_blocks.push_back(result);
    return result;
  }

  return allocMemBlockAt(size, cursor_addr);
}

bool MemoryArena::freeMemBlock(addr_t addr) {
  for (auto iter = memory_blocks.begin(); iter != memory_blocks.end(); ++iter) {
    if ((*iter)->addr != addr)
      continue;

    free_blocks.push_back(*iter);
    memory_blocks.erase(iter);
    std::sort(free_blocks.begin(), free_blocks.end(), [](const MemBlock *a, const MemBlock *b) {
      return a->addr < b->addr;
    });
    for (size_t i = 0; i + 1 < free_blocks.size();) {
      auto *block = free_blocks[i];
      auto *next = free_blocks[i + 1];
      if (block->addr + block->size == next->addr) {
        block->reset(block->addr, block->size + next->size);
        free_blocks.erase(free_blocks.begin() + i + 1);
        delete next;
      } else {
        ++i;
      }
    }
    if (!free_blocks.empty()) {
      auto *block = free_blocks.back();
      if (block->addr + block->size == cursor_addr) {
        cursor_addr = block->addr;
        free_blocks.pop_back();
        delete block;
      }
    }
    return true;
  }
  return false;
}

MemoryAllocator *MemoryAllocator::SharedAllocator() {
  static auto *allocator = new MemoryAllocator();
  return allocator;
}

CodeMemoryArena *MemoryAllocator::allocateCodeMemoryArena(uint32_t size) {
  std::lock_guard<std::recursive_mutex> lock(mutex_);
  if (size == 0 || size % OSMemory::PageSize() != 0)
    return nullptr;

  auto arena_addr = OSMemory::Allocate(size, kNoAccess);
  if (arena_addr == nullptr)
    return nullptr;
  if (!OSMemory::SetPermission(arena_addr, size, kReadExecute)) {
    OSMemory::Free(arena_addr, size);
    return nullptr;
  }

  auto result = new CodeMemoryArena((addr_t)arena_addr, (size_t)size);
  code_arenas.push_back(result);
  return result;
}

CodeMemBlock *MemoryAllocator::allocateExecBlock(uint32_t size) {
  std::lock_guard<std::recursive_mutex> lock(mutex_);
  if (size == 0)
    return nullptr;

  CodeMemBlock *block = nullptr;
  for (auto iter = code_arenas.begin(); iter != code_arenas.end(); iter++) {
    auto arena = static_cast<CodeMemoryArena *>(*iter);
    block = arena->allocMemBlock(size);
    if (block)
      break;
  }
  if (!block) {
    auto arena_size = ALIGN_CEIL(size, OSMemory::PageSize());
    auto arena = allocateCodeMemoryArena(arena_size);
    if (arena == nullptr)
      return nullptr;
    block = arena->allocMemBlock(size);
  }

  if (block)
    DLOG(0, "[memory allocator] allocate exec memory at: %p, size: %p", block->addr, block->size);
  return block;
}

uint8_t *MemoryAllocator::allocateExecMemory(uint32_t size) {
  std::lock_guard<std::recursive_mutex> lock(mutex_);
  auto block = allocateExecBlock(size);
  return block ? (uint8_t *)block->addr : nullptr;
}

uint8_t *MemoryAllocator::allocateExecMemory(uint8_t *buffer, uint32_t buffer_size) {
  std::lock_guard<std::recursive_mutex> lock(mutex_);
  auto mem = allocateExecMemory(buffer_size);
  if (mem == nullptr)
    return nullptr;
  auto ret = DobbyCodePatch(mem, buffer, buffer_size);
  if (ret != kMemoryOperationSuccess) {
    releaseMemory((addr_t)mem);
    return nullptr;
  }
  return mem;
}

DataMemoryArena *MemoryAllocator::allocateDataMemoryArena(uint32_t size) {
  std::lock_guard<std::recursive_mutex> lock(mutex_);
  uint32_t buffer_size = ALIGN_CEIL(size, OSMemory::PageSize());
  if (buffer_size == 0)
    return nullptr;

  void *buffer = OSMemory::Allocate(buffer_size, kNoAccess);
  if (buffer == nullptr)
    return nullptr;
  if (!OSMemory::SetPermission(buffer, buffer_size, kReadWrite)) {
    OSMemory::Free(buffer, buffer_size);
    return nullptr;
  }

  auto result = new DataMemoryArena((addr_t)buffer, (size_t)buffer_size);
  data_arenas.push_back(result);
  return result;
}

DataMemBlock *MemoryAllocator::allocateDataBlock(uint32_t size) {
  std::lock_guard<std::recursive_mutex> lock(mutex_);
  if (size == 0)
    return nullptr;

  DataMemBlock *block = nullptr;
  for (auto iter = data_arenas.begin(); iter != data_arenas.end(); iter++) {
    auto arena = static_cast<DataMemoryArena *>(*iter);
    block = arena->allocMemBlock(size);
    if (block)
      break;
  }
  if (!block) {
    auto arena = allocateDataMemoryArena(size);
    if (arena == nullptr)
      return nullptr;
    block = arena->allocMemBlock(size);
  }

  if (block)
    DLOG(0, "[memory allocator] allocate data memory at: %p, size: %p", block->addr, block->size);
  return block;
}

uint8_t *MemoryAllocator::allocateDataMemory(uint32_t size) {
  std::lock_guard<std::recursive_mutex> lock(mutex_);
  auto block = allocateDataBlock(size);
  return block ? (uint8_t *)block->addr : nullptr;
}

uint8_t *MemoryAllocator::allocateDataMemory(uint8_t *buffer, uint32_t buffer_size) {
  std::lock_guard<std::recursive_mutex> lock(mutex_);
  auto mem = allocateDataMemory(buffer_size);
  if (mem)
    memcpy(mem, buffer, buffer_size);
  return mem;
}

bool MemoryAllocator::releaseMemory(addr_t addr) {
  std::lock_guard<std::recursive_mutex> lock(mutex_);
#if defined(TARGET_ARCH_ARM)
  addr &= ~1;
#endif

  auto release_from_arenas = [&](std::vector<MemoryArena *> &arenas) {
    for (auto iter = arenas.begin(); iter != arenas.end(); ++iter) {
      auto *arena = *iter;
      if (!arena->freeMemBlock(addr))
        continue;
      if (arena->memory_blocks.empty()) {
        OSMemory::Free(reinterpret_cast<void *>(arena->addr), arena->size);
        delete arena;
        arenas.erase(iter);
      }
      return true;
    }
    return false;
  };

  return release_from_arenas(code_arenas) || release_from_arenas(data_arenas);
}
