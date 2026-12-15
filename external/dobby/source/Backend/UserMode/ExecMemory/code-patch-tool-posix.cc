
#include "dobby_internal.h"
#include "core/arch/Cpu.h"

#include <mutex>
#include <stdio.h>
#include <string.h>
#include <sys/mman.h>
#include <unistd.h>
#include <vector>

#if !defined(__APPLE__)
PUBLIC MemoryOperationError DobbyCodePatch(void *address, uint8_t *buffer, uint32_t buffer_size) {
#if defined(__ANDROID__) || defined(__linux__)
  if (buffer_size == 0)
    return kMemoryOperationSuccess;
  if (address == nullptr || buffer == nullptr)
    return kMemoryOperationError;

  const auto start = reinterpret_cast<uintptr_t>(address);
  if (start > UINTPTR_MAX - buffer_size)
    return kMemoryOperationError;

  const int page_size = static_cast<int>(sysconf(_SC_PAGESIZE));
  if (page_size <= 0)
    return kMemoryOperationError;

  static std::mutex patch_mutex;
  std::lock_guard<std::mutex> lock(patch_mutex);

  const uintptr_t page_mask = static_cast<uintptr_t>(page_size - 1);
  const uintptr_t first_page = start & ~page_mask;
  const uintptr_t last_page = (start + buffer_size - 1) & ~page_mask;

  struct PageProtection {
    uintptr_t address;
    int protection;
    bool resolved;
    bool changed;
  };
  std::vector<PageProtection> pages;
  for (uintptr_t page = first_page;; page += page_size) {
    pages.push_back({page, 0, false, false});
    if (page == last_page)
      break;
  }

  FILE *maps = fopen("/proc/self/maps", "r");
  if (maps == nullptr)
    return kMemoryOperationError;

  size_t resolved = 0;
  char line[2048];
  while (resolved < pages.size() && fgets(line, sizeof(line), maps) != nullptr) {
    unsigned long long region_start;
    unsigned long long region_end;
    char permissions[5];
    if (sscanf(line, "%llx-%llx %4s", &region_start, &region_end, permissions) != 3)
      continue;

    for (auto &page : pages) {
      if (page.resolved || page.address < region_start || page.address >= region_end)
        continue;
      if (page.address + page_size > region_end)
        continue;

      int protection = 0;
      protection |= permissions[0] == 'r' ? PROT_READ : 0;
      protection |= permissions[1] == 'w' ? PROT_WRITE : 0;
      protection |= permissions[2] == 'x' ? PROT_EXEC : 0;
      page.protection = protection;
      page.resolved = true;
      ++resolved;
    }
  }
  fclose(maps);
  if (resolved != pages.size())
    return kMemoryOperationError;

  size_t changed = 0;
  for (auto &page : pages) {
    const int writable_protection = page.protection | PROT_READ | PROT_WRITE;
    if (mprotect(reinterpret_cast<void *>(page.address), page_size, writable_protection) != 0)
      break;
    page.changed = true;
    ++changed;
  }
  if (changed != pages.size()) {
    for (auto &page : pages) {
      if (page.changed)
        mprotect(reinterpret_cast<void *>(page.address), page_size, page.protection);
    }
    return kMemoryOperationError;
  }

  memcpy(address, buffer, buffer_size);
  const auto clear_start = reinterpret_cast<addr_t>(address);
  ClearCache(address, reinterpret_cast<void *>(clear_start + buffer_size));

  bool restored = true;
  for (auto &page : pages) {
    if (mprotect(reinterpret_cast<void *>(page.address), page_size, page.protection) != 0)
      restored = false;
  }
  return restored ? kMemoryOperationSuccess : kMemoryOperationError;
#else
  return kMemoryOperationError;
#endif
}

#endif
