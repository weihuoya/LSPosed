#include "Interceptor.h"

Interceptor *Interceptor::SharedInstance() {
  static auto *instance = new Interceptor();
  return instance;
}

InterceptEntry *Interceptor::find(addr_t addr) {
  std::lock_guard<std::recursive_mutex> lock(mutex_);
  for (auto *entry : entries) {
    if (entry->patched_addr == addr) {
      return entry;
    }
  }
  return nullptr;
}

void Interceptor::add(InterceptEntry *entry) {
  std::lock_guard<std::recursive_mutex> lock(mutex_);
  entries.push_back(entry);
}

void Interceptor::remove(addr_t addr) {
  std::lock_guard<std::recursive_mutex> lock(mutex_);
  for (auto iter = entries.begin(); iter != entries.end(); iter++) {
    if ((*iter)->patched_addr == addr) {
      entries.erase(iter);
      break;
    }
  }
}

const InterceptEntry *Interceptor::getEntry(int i) {
  std::lock_guard<std::recursive_mutex> lock(mutex_);
  return entries[i];
}

int Interceptor::count() {
  std::lock_guard<std::recursive_mutex> lock(mutex_);
  return entries.size();
}
