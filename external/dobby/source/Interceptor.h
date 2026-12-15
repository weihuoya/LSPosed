#pragma once

#include <mutex>

#include "dobby_internal.h"
#include "InterceptEntry.h"

class Interceptor {
public:
  static Interceptor *SharedInstance();

  std::recursive_mutex &mutex() {
    return mutex_;
  }

public:
  InterceptEntry *find(addr_t addr);

  void remove(addr_t addr);

  void add(InterceptEntry *entry);

  const InterceptEntry *getEntry(int i);

  int count();

private:
  std::recursive_mutex mutex_;
  tinystl::vector<InterceptEntry *> entries;
};