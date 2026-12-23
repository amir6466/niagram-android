// Explicit source adapter preserving BGram's existing0..99 account indexes.
// Instances are lazy and remain stable for process lifetime. No config, auth,
// worker initialization, slot migration, logout or reset happens in this class.
#pragma once
#include <atomic>
#include <cstddef>
namespace niagram_transport_detail {
template<class T> struct ConstructAccount {T *operator()(int slot)const{return new T(slot);}};
template<class T,class Factory=ConstructAccount<T>> class LazyAccounts {
    std::atomic<T*> slots[100];std::atomic_flag locks[100];Factory factory;
    struct Guard {
        std::atomic_flag &lock;
        explicit Guard(std::atomic_flag &flag):lock(flag){while(lock.test_and_set(std::memory_order_acquire)){} }
        ~Guard(){lock.clear(std::memory_order_release);}
    };
public:
    static constexpr std::size_t capacity=100;
    LazyAccounts(){for(std::size_t i=0;i<capacity;i++){slots[i].store(nullptr,std::memory_order_relaxed);locks[i].clear(std::memory_order_relaxed);}}
    LazyAccounts(const LazyAccounts&)=delete;LazyAccounts&operator=(const LazyAccounts&)=delete;
    T *getOrNull(int slot){
        if(slot<0||static_cast<std::size_t>(slot)>=capacity)return nullptr;
        T *value=slots[slot].load(std::memory_order_acquire);if(value)return value;
        Guard guard(locks[slot]);value=slots[slot].load(std::memory_order_relaxed);
        if(!value){value=factory(slot);if(value)slots[slot].store(value,std::memory_order_release);}
        return value;
    }
    // No live slot replacement: deleting or reusing an authenticated native
    // session requires the separately reviewed generation/logout migration.
};
}
