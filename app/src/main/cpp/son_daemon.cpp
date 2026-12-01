#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <cstdint>
#include <cerrno>
#include <string>
#include <vector>
#include <unordered_map>
#include <dirent.h>
#include <unistd.h>
#include <fcntl.h>
#include <sys/socket.h>
#include <sys/un.h>
#include <sys/stat.h>

#include "Offsets_OB55.h"

struct BackupEntry {
    uintptr_t address;
    std::vector<uint8_t> originalBytes;
    bool active;
};

static std::unordered_map<std::string, BackupEntry> g_Backups;

static pid_t FindProcessId(const char* packageName) {
    DIR* dir = opendir("/proc");
    if (!dir) return -1;

    struct dirent* entry;
    char cmdlinePath[256];
    char cmdline[256];

    while ((entry = readdir(dir)) != nullptr) {
        if (entry->d_type != DT_DIR) continue;
        pid_t pid = atoi(entry->d_name);
        if (pid <= 0) continue;

        snprintf(cmdlinePath, sizeof(cmdlinePath), "/proc/%d/cmdline", pid);
        FILE* f = fopen(cmdlinePath, "r");
        if (!f) continue;

        memset(cmdline, 0, sizeof(cmdline));
        size_t n = fread(cmdline, 1, sizeof(cmdline) - 1, f);
        fclose(f);

        if (n > 0 && strcmp(cmdline, packageName) == 0) {
            closedir(dir);
            return pid;
        }
    }
    closedir(dir);
    return -1;
}

static uintptr_t FindModuleBase(pid_t pid, const char* moduleName) {
    char mapsPath[256];
    snprintf(mapsPath, sizeof(mapsPath), "/proc/%d/maps", pid);
    FILE* f = fopen(mapsPath, "r");
    if (!f) return 0;

    char line[512];
    uintptr_t base = 0;
    while (fgets(line, sizeof(line), f)) {
        if (strstr(line, moduleName)) {
            base = strtoull(line, nullptr, 16);
            break;
        }
    }
    fclose(f);
    return base;
}

static bool ReadProcessMemory(pid_t pid, uintptr_t addr, void* buf, size_t len) {
    char memPath[256];
    snprintf(memPath, sizeof(memPath), "/proc/%d/mem", pid);
    int fd = open(memPath, O_RDONLY);
    if (fd < 0) return false;
    ssize_t n = pread64(fd, buf, len, static_cast<off64_t>(addr));
    close(fd);
    return n == static_cast<ssize_t>(len);
}

static bool WriteProcessMemory(pid_t pid, uintptr_t addr, const void* buf, size_t len) {
    char memPath[256];
    snprintf(memPath, sizeof(memPath), "/proc/%d/mem", pid);
    int fd = open(memPath, O_RDWR);
    if (fd < 0) return false;
    ssize_t n = pwrite64(fd, buf, len, static_cast<off64_t>(addr));
    close(fd);
    return n == static_cast<ssize_t>(len);
}

static void HandleToggleCommand(const std::string& id, bool enable) {
    OB55_Config::PatchTarget* target = nullptr;
    for (auto& item : OB55_Config::PATCH_TABLE) {
        if (id == item.id) {
            target = &item;
            break;
        }
    }
    if (!target || target->rvaOffset == 0x0 || target->patchBytes.empty()) {
        return;
    }

    pid_t pid = FindProcessId(OB55_Config::TARGET_PACKAGE);
    if (pid <= 0) return;

    uintptr_t libBase = FindModuleBase(pid, OB55_Config::TARGET_LIB);
    if (libBase == 0) return;

    uintptr_t targetAddr = libBase + target->rvaOffset;
    size_t len = target->patchBytes.size();

    if (enable) {
        auto& backup = g_Backups[id];
        if (!backup.active) {
            backup.address = targetAddr;
            backup.originalBytes.resize(len);
            if (!ReadProcessMemory(pid, targetAddr, backup.originalBytes.data(), len)) {
                return;
            }
            backup.active = true;
        }
        WriteProcessMemory(pid, targetAddr, target->patchBytes.data(), len);
    } else {
        auto it = g_Backups.find(id);
        if (it != g_Backups.end() && it->second.active) {
            WriteProcessMemory(pid, it->second.address, it->second.originalBytes.data(), it->second.originalBytes.size());
            it->second.active = false;
        }
    }
}

int main() {
    if (geteuid() != 0) {
        return 1; // ต้องรันด้วยสิทธิ์ Root (uid 0)
    }

    int serverFd = socket(AF_UNIX, SOCK_STREAM, 0);
    if (serverFd < 0) return 1;

    struct sockaddr_un addr {};
    addr.sun_family = AF_UNIX;
    // Abstract Unix Domain Socket: "\0sonteen_sensi_sock"
    const char* sockName = "sonteen_sensi_sock";
    addr.sun_path[0] = '\0';
    memcpy(addr.sun_path + 1, sockName, strlen(sockName));
    socklen_t addrLen = offsetof(struct sockaddr_un, sun_path) + 1 + strlen(sockName);

    if (bind(serverFd, reinterpret_cast<struct sockaddr*>(&addr), addrLen) < 0) {
        close(serverFd);
        return 1;
    }

    listen(serverFd, 5);

    char buffer[256];
    while (true) {
        int clientFd = accept(serverFd, nullptr, nullptr);
        if (clientFd < 0) continue;

        memset(buffer, 0, sizeof(buffer));
        ssize_t n = read(clientFd, buffer, sizeof(buffer) - 1);
        close(clientFd);

        if (n <= 0) continue;
        std::string msg(buffer);
        while (!msg.empty() && (msg.back() == '\n' || msg.back() == '\r')) {
            msg.pop_back();
        }

        size_t sep = msg.find(':');
        if (sep == std::string::npos) continue;

        std::string cmd = msg.substr(0, sep);
        int state = atoi(msg.substr(sep + 1).c_str());

        if (cmd == "EXIT") {
            // คืนค่าไบต์เดิมทั้งหมดก่อนปิด Daemon
            for (auto& pair : g_Backups) {
                if (pair.second.active) {
                    HandleToggleCommand(pair.first, false);
                }
            }
            break;
        }

        HandleToggleCommand(cmd, state == 1);
    }

    close(serverFd);
    return 0;
}
