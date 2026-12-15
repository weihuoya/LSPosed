#pragma once

#include "MemoryAllocator/AssemblyCodeBuilder.h"

class InterceptRouting;

CodeBufferBase *GenerateNormalTrampolineBuffer(addr_t from, addr_t to, InterceptRouting *routing);