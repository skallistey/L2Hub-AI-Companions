#define NOMINMAX
#include <windows.h>
#include <tlhelp32.h>
#include <commctrl.h>
#include <shlobj.h>
#include <winhttp.h>
#include <bcrypt.h>
#include <shellapi.h>
#include <shlwapi.h>
#include "resource.h"
#include <filesystem>
#include <fstream>
#include <sstream>
#include <string>
#include <vector>
#include <algorithm>
#include <iomanip>
#include <ctime>

#pragma comment(lib, "comctl32.lib")
#pragma comment(lib, "shell32.lib")
#pragma comment(lib, "ole32.lib")
#pragma comment(lib, "winhttp.lib")
#pragma comment(lib, "bcrypt.lib")
#pragma comment(lib, "shlwapi.lib")

namespace fs = std::filesystem;
// APP_VERSION is assigned by build-updater.yml from the latest published manifest.
// CI build pipeline: native updater version is generated from the latest published manifest.
static constexpr wchar_t APP_VERSION[] = L"1.2.0.3";
static constexpr wchar_t PRODUCT[] = L"L2Hub AI Companions";
static constexpr wchar_t REPO[] = L"skallistey/L2Hub-AI-Companions";
static constexpr wchar_t MANIFEST_URL[] = L"https://github.com/skallistey/L2Hub-AI-Companions/releases/download/latest/latest.json";
static constexpr wchar_t APP_ASSET[] = L"L2Hub-AI-Companions.exe";
static constexpr unsigned long long MAX_DOWNLOAD = 300ull * 1024 * 1024;

static std::wstring g_status, g_details, g_home;
static HWND g_window{}, g_statusLabel{}, g_detailsLabel{}, g_homeEdit{}, g_progress{};
static bool g_busy = false;
static fs::path g_base, g_downloads;
static std::wstring g_manifest;

static std::wstring widen(const std::string& s) {
    if (s.empty()) return {};
    int n = MultiByteToWideChar(CP_UTF8, MB_ERR_INVALID_CHARS, s.data(), (int)s.size(), nullptr, 0);
    if (!n) return {};
    std::wstring out(n, L'\0');
    MultiByteToWideChar(CP_UTF8, 0, s.data(), (int)s.size(), out.data(), n);
    return out;
}
static std::string narrow(const std::wstring& s) {
    if (s.empty()) return {};
    int n = WideCharToMultiByte(CP_UTF8, 0, s.data(), (int)s.size(), nullptr, 0, nullptr, nullptr);
    std::string out(n, '\0');
    WideCharToMultiByte(CP_UTF8, 0, s.data(), (int)s.size(), out.data(), n, nullptr, nullptr);
    return out;
}
static size_t jsonValueStart(const std::wstring& json, const std::wstring& key) {
    const std::wstring needle = L"\"" + key + L"\"";
    size_t p = json.find(needle);
    if (p == std::wstring::npos) return p;
    p = json.find(L':', p + needle.size());
    if (p == std::wstring::npos) return p;
    ++p;
    while (p < json.size() && iswspace(json[p])) ++p;
    return p;
}
static std::wstring jsonString(const std::wstring& json, const std::wstring& key) {
    size_t p = jsonValueStart(json, key);
    if (p == std::wstring::npos || p >= json.size() || json[p] != L'"') return {};
    std::wstring out;
    for (++p; p < json.size(); ++p) {
        wchar_t c = json[p];
        if (c == L'"') return out;
        if (c != L'\\') { out += c; continue; }
        if (++p >= json.size()) return {};
        c = json[p];
        switch (c) {
        case L'"': out += L'"'; break;
        case L'\\': out += L'\\'; break;
        case L'/': out += L'/'; break;
        case L'b': out += L'\b'; break;
        case L'f': out += L'\f'; break;
        case L'n': out += L'\n'; break;
        case L'r': out += L'\r'; break;
        case L't': out += L'\t'; break;
        case L'u': {
            if (p + 4 >= json.size()) return {};
            unsigned value = 0;
            for (int i = 1; i <= 4; ++i) {
                wchar_t h = json[p + i];
                value <<= 4;
                if (h >= L'0' && h <= L'9') value += h - L'0';
                else if (h >= L'a' && h <= L'f') value += h - L'a' + 10;
                else if (h >= L'A' && h <= L'F') value += h - L'A' + 10;
                else return {};
            }
            out += static_cast<wchar_t>(value);
            p += 4;
            break;
        }
        default: return {};
        }
    }
    return {};
}
static std::wstring jsonArray(const std::wstring& json, const std::wstring& key) {
    size_t p = jsonValueStart(json, key);
    if (p == std::wstring::npos || p >= json.size() || json[p] != L'[') return {};
    const size_t start = ++p;
    int depth = 1;
    bool quoted = false, escaped = false;
    for (; p < json.size(); ++p) {
        wchar_t c = json[p];
        if (quoted) {
            if (escaped) escaped = false;
            else if (c == L'\\') escaped = true;
            else if (c == L'"') quoted = false;
            continue;
        }
        if (c == L'"') quoted = true;
        else if (c == L'[') ++depth;
        else if (c == L']' && --depth == 0) return json.substr(start, p - start);
    }
    return {};
}
static unsigned long long jsonUnsigned(const std::wstring& json, const std::wstring& key) {
    size_t p = jsonValueStart(json, key);
    if (p == std::wstring::npos) return 0;
    size_t start = p;
    while (p < json.size() && json[p] >= L'0' && json[p] <= L'9') ++p;
    if (p == start) return 0;
    return _wcstoui64(json.substr(start, p - start).c_str(), nullptr, 10);
}
static bool jsonTrue(const std::wstring& json, const std::wstring& key) {
    size_t p = jsonValueStart(json, key);
    return p != std::wstring::npos && json.compare(p, 4, L"true") == 0;
}
static std::wstring jsonEscape(const std::wstring& s) {
    std::wstring out;
    for(wchar_t c:s){
        if(c==L'\\' || c==L'"'){out+=L'\\';out+=c;}
        else if(c==L'\n')out+=L"\\n";
        else if(c==L'\r')out+=L"\\r";
        else if(c==L'\t')out+=L"\\t";
        else out+=c;
    }
    return out;
}
static bool validHash(const std::wstring& s) {
    return s.size()==64 && std::all_of(s.begin(),s.end(),[](wchar_t c){return iswxdigit(c)!=0;});
}
static bool versionNewer(const std::wstring& a, const std::wstring& b) {
    auto parse=[](const std::wstring& s) {
        std::vector<int> v; std::wstringstream ss(s); std::wstring p;
        while(std::getline(ss,p,L'.')) { try { v.push_back(std::stoi(p)); } catch(...) { v.push_back(0); } }
        return v;
    };
    auto x=parse(a), y=parse(b);
    for(size_t i=0;i<std::max(x.size(),y.size());++i) {
        int l=i<x.size()?x[i]:0, r=i<y.size()?y[i]:0;
        if(l!=r) return l>r;
    }
    return false;
}
static void logLine(const std::wstring& s) {
    std::wofstream f(g_base/L"updater.log",std::ios::app);
    if(f) { f<<s<<L"\n"; f.flush(); }
}
static LONG WINAPI updaterCrashHandler(EXCEPTION_POINTERS* ep) {
    wchar_t line[256]{};
    DWORD code=ep && ep->ExceptionRecord ? ep->ExceptionRecord->ExceptionCode : 0;
    void* address=ep && ep->ExceptionRecord ? ep->ExceptionRecord->ExceptionAddress : nullptr;
    swprintf_s(line,L"Unhandled native exception: code=0x%08lX address=%p\r\n",code,address);
    HANDLE h=CreateFileW((g_base/L"updater-crash.log").c_str(),FILE_APPEND_DATA,FILE_SHARE_READ|FILE_SHARE_WRITE,nullptr,OPEN_ALWAYS,FILE_ATTRIBUTE_NORMAL,nullptr);
    if(h!=INVALID_HANDLE_VALUE){DWORD written=0;WriteFile(h,line,(DWORD)(wcslen(line)*sizeof(wchar_t)),&written,nullptr);CloseHandle(h);}
    return EXCEPTION_EXECUTE_HANDLER;
}
static void setStatus(const std::wstring& s, const std::wstring& d=L"") {
    g_status=s; if(!d.empty()) g_details=d;
    if(g_statusLabel) SetWindowTextW(g_statusLabel,g_status.c_str());
    if(g_detailsLabel) SetWindowTextW(g_detailsLabel,g_details.c_str());
}
static bool httpGet(const std::wstring& url, std::vector<unsigned char>& bytes, unsigned long long limit, HWND progress=nullptr) {
    URL_COMPONENTS u{}; u.dwStructSize=sizeof(u);
    wchar_t host[256]{}, path[2048]{};
    u.lpszHostName=host; u.dwHostNameLength=255; u.lpszUrlPath=path; u.dwUrlPathLength=2047;
    if(!WinHttpCrackUrl(url.c_str(),0,0,&u) || u.nScheme!=INTERNET_SCHEME_HTTPS) return false;
    HINTERNET session=WinHttpOpen(L"L2Hub-AI-Companions-Native/1.1",WINHTTP_ACCESS_TYPE_AUTOMATIC_PROXY,WINHTTP_NO_PROXY_NAME,WINHTTP_NO_PROXY_BYPASS,0);
    if(!session) return false;
    WinHttpSetTimeouts(session,15000,15000,30000,60000);
    HINTERNET connect=WinHttpConnect(session,host,u.nPort,0);
    HINTERNET req=connect?WinHttpOpenRequest(connect,L"GET",std::wstring(path,u.dwUrlPathLength).c_str(),nullptr,WINHTTP_NO_REFERER,WINHTTP_DEFAULT_ACCEPT_TYPES,WINHTTP_FLAG_SECURE):nullptr;
    bool ok=false;
    if(req) {
        // GitHub release assets are served through an HTTPS redirect to a CDN.
        // Make redirect handling explicit instead of relying on WinHTTP defaults.
        DWORD redirectPolicy=WINHTTP_OPTION_REDIRECT_POLICY_ALWAYS;
        WinHttpSetOption(req,WINHTTP_OPTION_REDIRECT_POLICY,&redirectPolicy,sizeof(redirectPolicy));
        if(!WinHttpSendRequest(req,WINHTTP_NO_ADDITIONAL_HEADERS,0,WINHTTP_NO_REQUEST_DATA,0,0,0)) {
            logLine(L"HTTP send failed: "+std::wstring(path,u.dwUrlPathLength)+L" winerr="+std::to_wstring(GetLastError()));
        } else if(!WinHttpReceiveResponse(req,nullptr)) {
            logLine(L"HTTP receive failed: "+std::wstring(path,u.dwUrlPathLength)+L" winerr="+std::to_wstring(GetLastError()));
        } else {
            DWORD status=0, sz=sizeof(status);
            if(WinHttpQueryHeaders(req,WINHTTP_QUERY_STATUS_CODE|WINHTTP_QUERY_FLAG_NUMBER,WINHTTP_HEADER_NAME_BY_INDEX,&status,&sz,WINHTTP_NO_HEADER_INDEX)) {
                logLine(L"HTTP status "+std::to_wstring(status)+L": "+std::wstring(path,u.dwUrlPathLength));
            } else {
                logLine(L"HTTP status query failed: winerr="+std::to_wstring(GetLastError()));
            }
            if(status>=200 && status<300) {
                ok=true; bytes.clear();
            for(;;) {
                DWORD avail=0; if(!WinHttpQueryDataAvailable(req,&avail)) {ok=false;break;}
                if(!avail) break;
                if(bytes.size()+avail>limit) {ok=false;break;}
                size_t old=bytes.size(); bytes.resize(old+avail); DWORD read=0;
                if(!WinHttpReadData(req,bytes.data()+old,avail,&read)) {ok=false;break;}
                bytes.resize(old+read);
                if(progress) SendMessageW(progress,PBM_SETPOS,(WPARAM)std::min(100ull,bytes.size()*100ull/limit),0);
            }
            }
        }
    }
    if(req) WinHttpCloseHandle(req); if(connect) WinHttpCloseHandle(connect); WinHttpCloseHandle(session);
    return ok;
}
static std::wstring sha256(const fs::path& file) {
    // Keep the read buffer on the heap. A 1 MiB local array can exhaust
    // the default Windows thread stack before BCrypt starts hashing.
    std::ifstream in(file,std::ios::binary);
    if(!in) { logLine(L"SHA256 cannot open: "+file.wstring()); return {}; }

    BCRYPT_ALG_HANDLE alg{};
    BCRYPT_HASH_HANDLE hash{};
    DWORD objLen=0, got=0, hashLen=0;
    NTSTATUS status=BCryptOpenAlgorithmProvider(&alg,BCRYPT_SHA256_ALGORITHM,nullptr,0);
    if(status<0) { logLine(L"SHA256 BCryptOpenAlgorithmProvider failed: "+std::to_wstring((unsigned long)status)); return {}; }

    status=BCryptGetProperty(alg,BCRYPT_OBJECT_LENGTH,(PUCHAR)&objLen,sizeof(objLen),&got,0);
    if(status>=0) status=BCryptGetProperty(alg,BCRYPT_HASH_LENGTH,(PUCHAR)&hashLen,sizeof(hashLen),&got,0);
    if(status<0 || objLen==0 || hashLen!=32) {
        logLine(L"SHA256 BCryptGetProperty failed: "+std::to_wstring((unsigned long)status));
        BCryptCloseAlgorithmProvider(alg,0);
        return {};
    }

    std::vector<UCHAR> obj(objLen), digest(hashLen);
    status=BCryptCreateHash(alg,&hash,obj.data(),objLen,nullptr,0,0);
    if(status<0) {
        logLine(L"SHA256 BCryptCreateHash failed: "+std::to_wstring((unsigned long)status));
        BCryptCloseAlgorithmProvider(alg,0);
        return {};
    }

    std::vector<UCHAR> buffer(64*1024);
    bool readOk=true;
    while(in) {
        in.read(reinterpret_cast<char*>(buffer.data()),static_cast<std::streamsize>(buffer.size()));
        const std::streamsize count=in.gcount();
        if(count>0) {
            status=BCryptHashData(hash,buffer.data(),static_cast<ULONG>(count),0);
            if(status<0) { readOk=false; break; }
        }
    }
    const bool good=readOk && in.eof() && BCryptFinishHash(hash,digest.data(),hashLen,0)>=0;
    BCryptDestroyHash(hash);
    BCryptCloseAlgorithmProvider(alg,0);
    if(!good) {
        logLine(L"SHA256 hashing failed: "+file.filename().wstring());
        return {};
    }

    std::wstringstream out;
    out<<std::hex<<std::setfill(L'0');
    for(const auto byte:digest) out<<std::setw(2)<<(unsigned)byte;
    return out.str();
}
static bool download(const std::wstring& url,const std::wstring& expected,const fs::path& dest) {
    if(!validHash(expected)) return false;
    std::vector<unsigned char> data;
    if(!httpGet(url,data,MAX_DOWNLOAD,g_progress)){logLine(L"DOWNLOAD HTTP failed: "+dest.filename().wstring()+L" error="+std::to_wstring(GetLastError()));return false;}
    logLine(L"DOWNLOAD HTTP complete: "+dest.filename().wstring()+L" bytes="+std::to_wstring(data.size()));
    logLine(L"DOWNLOAD begin: "+dest.filename().wstring());
    fs::path temp=dest; temp+=L".part";
    fs::create_directories(dest.parent_path());
    {std::ofstream f(temp,std::ios::binary|std::ios::trunc); if(!f){logLine(L"DOWNLOAD cannot create .part: "+temp.wstring());return false;} f.write((char*)data.data(),(std::streamsize)data.size()); f.flush(); if(!f){f.close();fs::remove(temp);logLine(L"DOWNLOAD write failed: "+temp.wstring());return false;}}
    logLine(L"DOWNLOAD .part written; hashing: "+temp.filename().wstring());
    std::wstring actual=sha256(temp);
    if(actual.empty()||_wcsicmp(actual.c_str(),expected.c_str())!=0) {logLine(L"DOWNLOAD SHA-256 mismatch: "+dest.filename().wstring()+L" actual="+actual);fs::remove(temp);return false;}
    logLine(L"DOWNLOAD SHA-256 verified: "+dest.filename().wstring());
    std::error_code ec; fs::remove(dest,ec); ec.clear(); fs::rename(temp,dest,ec);
    if(ec){logLine(L"DOWNLOAD rename failed: "+std::to_wstring(ec.value()));fs::remove(temp);return false;} logLine(L"DOWNLOAD complete: "+dest.filename().wstring()); return true;
}
static bool saveBytes(const fs::path& p,const std::vector<unsigned char>& b) {
    fs::create_directories(p.parent_path()); std::ofstream f(p,std::ios::binary|std::ios::trunc);
    if(!f)return false; f.write((const char*)b.data(),b.size()); return !!f;
}
static std::wstring chooseFolder() {
    BROWSEINFOW bi{}; bi.lpszTitle=L"Выберите папку L2Hub HOME (с profiles и servers)";
    bi.ulFlags=BIF_RETURNONLYFSDIRS|BIF_NEWDIALOGSTYLE;
    PIDLIST_ABSOLUTE id=SHBrowseForFolderW(&bi); if(!id)return {};
    wchar_t path[MAX_PATH]{}; SHGetPathFromIDListW(id,path); CoTaskMemFree(id); return path;
}
static bool resolveServer(const fs::path& home,fs::path& server) {
    fs::path profile=home/L"profiles"/L"ct26_highfive.json";
    std::ifstream f(profile,std::ios::binary); if(!f)return false;
    std::string raw((std::istreambuf_iterator<char>(f)),{});
    std::wstring j=widen(raw), id=jsonString(j,L"id"), rel=jsonString(j,L"server");
    if(id!=L"ct26_highfive" || rel.empty()) return false;
    fs::path r(rel); if(r.is_absolute()) return false;
    for(auto& part:r) if(part==L"..") return false;
    auto base=fs::weakly_canonical(home), candidate=fs::weakly_canonical(home/r);
    std::error_code pathError;
    auto relative=fs::relative(candidate,base,pathError);
    if(pathError || relative.empty() || relative.is_absolute()) return false;
    for(const auto& part:relative) if(part==L"..") return false;
    server=candidate;
    return fs::is_directory(server/L"libs") && fs::is_directory(server/L"game") && fs::is_directory(server/L"login");
}
static bool safePackagePath(const std::wstring& input) {
    // Validate portable relative paths before constructing filesystem paths.
    // ZIP manifests use '/', but accept and normalize Windows separators too.
    if(input.empty()) return false;
    std::wstring n=input;
    for(auto& ch:n) {
        if(ch==L'\\') ch=L'/';
        if(ch==L':') return false; // drive names and alternate data streams
    }
    if(n.empty() || n.front()==L'/') return false;
    size_t pos=0;
    while(pos<=n.size()) {
        const size_t slash=n.find(L'/',pos);
        const size_t stop=(slash==std::wstring::npos)?n.size():slash;
        const std::wstring part=n.substr(pos,stop-pos);
        if(part.empty() || part==L"." || part==L"..") return false;
        if(slash==std::wstring::npos) break;
        pos=slash+1;
    }
    const bool libraryJar=(n.rfind(L"libs/",0)==0) &&
        n.size()>9 && n.substr(n.size()-4)==L".jar";
    const bool gameCore=(n==L"game/GameServer.jar");
    const bool companionData=(n==L"game/data/L2HubPhantoms.xml");
    const bool htmlResource=(n.rfind(L"game/data/html/",0)==0) && n.size()>15;
    const bool scriptResource=(n.rfind(L"game/data/scripts/",0)==0) && n.size()>19;
    const bool companionWeb=(n.rfind(L"web/companion-control/",0)==0) && n.size()>22;
    return libraryJar||gameCore||companionData||htmlResource||scriptResource||companionWeb;
}
struct Entry {std::wstring path,hash,oldHash,expectedOriginal; unsigned long long size=0; bool existed=false;};
static std::vector<std::wstring> objectBlocks(const std::wstring& array) {
    std::vector<std::wstring> out; int depth=0; size_t start=0; bool quoted=false,esc=false;
    for(size_t i=0;i<array.size();++i){wchar_t c=array[i];if(quoted){if(esc)esc=false;else if(c==L'\\')esc=true;else if(c==L'"')quoted=false;continue;}
        if(c==L'"'){quoted=true;continue;} if(c==L'{'){if(depth++==0)start=i;} else if(c==L'}'&&--depth==0)out.push_back(array.substr(start,i-start+1));}
    return out;
}
static bool extractZip(const fs::path& zip,const fs::path& out) {
    logLine(L"EXTRACT begin: "+zip.wstring());
    fs::create_directories(out);
    std::wstring cmd=L"tar.exe -xf \""+zip.wstring()+L"\" -C \""+out.wstring()+L"\"";
    STARTUPINFOW si{};si.cb=sizeof(si); PROCESS_INFORMATION pi{};
    std::vector<wchar_t> buf(cmd.begin(),cmd.end());buf.push_back(0);
    if(!CreateProcessW(nullptr,buf.data(),nullptr,nullptr,FALSE,CREATE_NO_WINDOW,nullptr,nullptr,&si,&pi)) {logLine(L"EXTRACT CreateProcess(tar.exe) failed: "+std::to_wstring(GetLastError()));return false;}
    logLine(L"EXTRACT tar.exe started pid="+std::to_wstring(pi.dwProcessId));
    DWORD wait=WaitForSingleObject(pi.hProcess,120000),code=1;
    if(wait==WAIT_TIMEOUT){logLine(L"EXTRACT timeout after 120 seconds; terminating tar.exe");TerminateProcess(pi.hProcess,1460);WaitForSingleObject(pi.hProcess,5000);}
    else if(wait==WAIT_FAILED){logLine(L"EXTRACT wait failed: "+std::to_wstring(GetLastError()));}
    GetExitCodeProcess(pi.hProcess,&code);
    CloseHandle(pi.hThread);CloseHandle(pi.hProcess);
    logLine(L"EXTRACT process finished wait="+std::to_wstring(wait)+L" exit="+std::to_wstring(code));
    return wait==WAIT_OBJECT_0 && code==0;
}
static bool readText(const fs::path& p,std::wstring& out) {
    std::ifstream f(p,std::ios::binary);if(!f)return false;std::string s((std::istreambuf_iterator<char>(f)),{});out=widen(s);return true;
}
static bool writeTextAtomic(const fs::path& p,const std::wstring& s) {
    fs::create_directories(p.parent_path());fs::path t=p;t+=L".tmp";
    {std::ofstream f(t,std::ios::binary|std::ios::trunc);auto u=narrow(s);f.write(u.data(),u.size());f.flush();if(!f)return false;}
    return MoveFileExW(t.c_str(),p.c_str(),MOVEFILE_REPLACE_EXISTING|MOVEFILE_WRITE_THROUGH)!=FALSE;
}
static std::wstring timestamp() {
    SYSTEMTIME t{};GetLocalTime(&t);wchar_t b[64];swprintf_s(b,L"%04u%02u%02u-%02u%02u%02u",t.wYear,t.wMonth,t.wDay,t.wHour,t.wMinute,t.wSecond);return b;
}
static bool rollbackComponents(const fs::path& home,std::wstring& result);
static bool installComponents(const fs::path& home,const fs::path& zip,std::wstring& result) {
    fs::path server;
    if(!resolveServer(home,server)){result=L"Не найдена корректная установка High Five в выбранной папке HOME.";return false;}
    fs::path stage=g_downloads/L"component-stage";
    std::error_code ec;
    fs::remove_all(stage,ec);
    if(!extractZip(zip,stage)){result=L"Не удалось распаковать ZIP (требуется встроенный в Windows tar.exe).";return false;}
    std::wstring meta;
    if(!readText(stage/L"manifest.json",meta)){result=L"В ZIP отсутствует manifest.json.";return false;}
    if(jsonString(meta,L"product")!=PRODUCT||jsonString(meta,L"target")!=L"ct26_highfive"){result=L"Пакет предназначен не для L2Hub AI Companions / High Five.";return false;}
    std::wstring ver=jsonString(meta,L"version");
    std::wstring filesArray=jsonArray(meta,L"files");
    if(ver.empty()||filesArray.empty()){result=L"Некорректный список файлов в manifest.json.";return false;}
    auto blocks=objectBlocks(filesArray);
    if(blocks.empty()){result=L"Пакет не содержит файлов.";return false;}

    std::vector<Entry> entries;
    for(const auto& block:blocks) {
        Entry e;
        e.path=jsonString(block,L"path");
        e.hash=jsonString(block,L"sha256");
        e.size=jsonUnsigned(block,L"size");
        e.expectedOriginal=jsonString(block,L"expected_original_sha256");
        if(!safePackagePath(e.path)||!validHash(e.hash)||e.size==0){result=L"В манифесте найден недопустимый путь, размер или SHA-256.";return false;}
        fs::path src=stage/fs::path(e.path);
        if(!fs::is_regular_file(src)||fs::file_size(src)!=e.size||_wcsicmp(sha256(src).c_str(),e.hash.c_str())!=0){
            result=L"Контрольная сумма или размер пакета не совпадает: "+e.path;return false;
        }
        entries.push_back(e);
    }

    const fs::path state=server/L".l2hub-ai-companions"/L"installed-jars.json";
    const bool upgrading=fs::is_regular_file(state);
    fs::path originalBackup;
    std::wstring previousVersion;
    struct PreviousEntry { std::wstring path,oldHash,newHash; bool existed=false; };
    std::vector<PreviousEntry> previous;

    if(upgrading) {
        std::wstring previousState;
        if(!readText(state,previousState)){result=L"Не удалось прочитать состояние предыдущей установки. Файлы не изменены.";return false;}
        previousVersion=jsonString(previousState,L"version");
        const std::wstring backupRel=jsonString(previousState,L"backup");
        if(previousVersion.empty()||backupRel.empty()||backupRel.find(L"..")!=std::wstring::npos||fs::path(backupRel).is_absolute()){
            result=L"Запись предыдущей установки повреждена. Файлы не изменены.";return false;
        }
        originalBackup=server/L".l2hub-ai-companions"/fs::path(backupRel);
        const auto oldBlocks=objectBlocks(jsonArray(previousState,L"files"));
        if(oldBlocks.empty()){result=L"В записи предыдущей установки отсутствует список файлов. Файлы не изменены.";return false;}
        for(const auto& block:oldBlocks) {
            PreviousEntry old;
            old.path=jsonString(block,L"path");
            old.oldHash=jsonString(block,L"old_sha256");
            old.newHash=jsonString(block,L"new_sha256");
            old.existed=jsonTrue(block,L"existed");
            if(!safePackagePath(old.path)||!validHash(old.newHash)||(old.existed&&!validHash(old.oldHash))){
                result=L"Запись предыдущей установки содержит некорректные контрольные суммы. Файлы не изменены.";return false;
            }
            const fs::path current=server/fs::path(old.path);
            if(!fs::is_regular_file(current)){
                result=L"Установленный файл отсутствует: "+old.path+L". Ничего не перезаписано.";return false;
            }
            const std::wstring currentHash=sha256(current);
            if(currentHash.empty()){
                result=L"Не удалось проверить SHA-256 установленного файла: "+old.path+L". Ничего не перезаписано.";return false;
            }
            if(_wcsicmp(currentHash.c_str(),old.newHash.c_str())!=0){
                // Keep the current modified file before replacing it. The original
                // first-install rollback snapshot remains untouched.
                const fs::path changedBackup=server/L".l2hub-ai-companions"/L"backups"/L"modified-before-update"/timestamp()/fs::path(old.path);
                std::error_code changedBackupError;
                fs::create_directories(changedBackup.parent_path(),changedBackupError);
                if(changedBackupError){
                    result=L"Не удалось создать резервную папку изменённого файла: "+old.path+L". Обновление остановлено.";return false;
                }
                fs::copy_file(current,changedBackup,fs::copy_options::overwrite_existing,changedBackupError);
                if(changedBackupError){
                    result=L"Не удалось сохранить изменённый файл перед обновлением: "+old.path+L". Ничего не перезаписано.";return false;
                }
                logLine(L"UPGRADE preserving modified installed file before replacement: "+old.path+L" backup="+changedBackup.wstring());
            }
            if(old.existed) {
                const fs::path original=originalBackup/fs::path(old.path);
                if(!fs::is_regular_file(original)||_wcsicmp(sha256(original).c_str(),old.oldHash.c_str())!=0){
                    result=L"Оригинальная резервная копия отсутствует или повреждена: "+old.path+L". Ничего не перезаписано.";return false;
                }
            }
            previous.push_back(old);
        }
        if(previous.size()>entries.size()){
            result=L"Новая версия пакета не содержит часть файлов предыдущей установки. Удаление файлов из пакета пока не поддерживается; ничего не изменено.";return false;
        }
        for(auto& old:previous) {
            const auto it=std::find_if(entries.begin(),entries.end(),[&](const Entry& e){return e.path==old.path;});
            if(it==entries.end()){
                result=L"Новый пакет не содержит ранее установленный файл: "+old.path+L". Ничего не изменено.";return false;
            }
        }
        for(auto& e:entries) {
            auto it=std::find_if(previous.begin(),previous.end(),[&](const PreviousEntry& p){return p.path==e.path;});
            if(it!=previous.end()) {
                e.existed=it->existed;
                e.oldHash=it->oldHash;
                continue;
            }

            // Newly introduced package paths get their own baseline entry and are
            // added to the original rollback snapshot before any target is replaced.
            const fs::path target=server/fs::path(e.path);
            e.existed=fs::is_regular_file(target);
            e.oldHash=e.existed?sha256(target):L"";
            // A newly introduced package path may already exist on the server.
            // If no upstream baseline hash is supplied, preserve the existing file
            // in the original rollback snapshot and allow replacement. Rollback
            // remains lossless because old_sha256 and the original bytes are saved.
            // When a baseline hash is supplied, it must still match exactly.
            if(!e.expectedOriginal.empty() && (!e.existed || _wcsicmp(e.oldHash.c_str(),e.expectedOriginal.c_str())!=0)) {
                result=L"Новый файл пакета не совпадает с ожидаемой исходной базой: "+e.path+L". Ничего не изменено.";return false;
            }
            if(e.existed) {
                const fs::path saved=originalBackup/fs::path(e.path);
                fs::create_directories(saved.parent_path());
                std::error_code backupError;
                fs::copy_file(target,saved,fs::copy_options::overwrite_existing,backupError);
                if(backupError) {result=L"Не удалось добавить исходный файл в резервную копию: "+e.path;return false;}
            }
        }
        logLine(L"UPGRADE verified installed version="+previousVersion+L"; original rollback backup extended for new package paths="+originalBackup.wstring());
    } else {
        for(auto& e:entries) {
            const fs::path target=server/fs::path(e.path);
            e.existed=fs::is_regular_file(target);
            e.oldHash=e.existed?sha256(target):L"";
            if(!e.expectedOriginal.empty()&&(!e.existed||_wcsicmp(e.oldHash.c_str(),e.expectedOriginal.c_str())!=0)){
                result=L"Исходный файл не соответствует ожидаемой чистой базе: "+e.path;return false;
            }
        }
        originalBackup=server/L".l2hub-ai-companions"/L"backups"/timestamp();
        for(const auto& e:entries) if(e.existed) {
            const fs::path saved=originalBackup/fs::path(e.path);
            fs::create_directories(saved.parent_path());
            fs::copy_file(server/fs::path(e.path),saved,fs::copy_options::overwrite_existing,ec);
            if(ec){result=L"Не удалось создать исходную резервную копию: "+e.path;return false;}
        }
        logLine(L"CLEAN INSTALL baseline verified; original backup="+originalBackup.wstring());
    }

    const fs::path transaction=server/L".l2hub-ai-companions"/L"transactions"/timestamp();
    for(const auto& e:entries) {
        const fs::path current=server/fs::path(e.path);
        if(fs::is_regular_file(current)) {
            const fs::path saved=transaction/fs::path(e.path);
            fs::create_directories(saved.parent_path());
            fs::copy_file(current,saved,fs::copy_options::overwrite_existing,ec);
            if(ec){result=L"Не удалось сохранить текущую версию перед обновлением: "+e.path;return false;}
        }
    }
    auto restoreTransaction=[&]() {
        std::error_code restoreError;
        for(const auto& e:entries) {
            const fs::path current=server/fs::path(e.path);
            const fs::path saved=transaction/fs::path(e.path);
            if(fs::is_regular_file(saved)) {
                fs::copy_file(saved,current,fs::copy_options::overwrite_existing,restoreError);
                if(restoreError) return false;
            } else if(!e.existed) {
                fs::remove(current,restoreError);
                if(restoreError) return false;
            }
        }
        return true;
    };
    for(const auto& e:entries) {
        const fs::path source=stage/fs::path(e.path);
        const fs::path target=server/fs::path(e.path);
        fs::path temp=target;temp+=L".ai-companions.tmp";
        fs::create_directories(target.parent_path());
        fs::copy_file(source,temp,fs::copy_options::overwrite_existing,ec);
        if(ec){result=L"Не удалось подготовить файл: "+e.path;restoreTransaction();return false;}
        fs::remove(target,ec);ec.clear();
        fs::rename(temp,target,ec);
        if(ec){result=L"Не удалось заменить файл: "+e.path;restoreTransaction();return false;}
    }

    std::wstring backupRel;
    if(upgrading) {
        const fs::path root=server/L".l2hub-ai-companions";
        backupRel=fs::relative(originalBackup,root,ec).generic_wstring();
        if(ec||backupRel.empty()||backupRel.find(L"..")!=std::wstring::npos){
            result=L"Не удалось сохранить ссылку на исходную резервную копию.";restoreTransaction();return false;
        }
    } else backupRel=L"backups/"+originalBackup.filename().wstring();

    std::wstring stateJson=L"{\n  \"product\": \"L2Hub AI Companions\",\n  \"target\": \"ct26_highfive\",\n  \"version\": \""+ver+L"\",\n  \"backup\": \""+jsonEscape(backupRel)+L"\",\n  \"files\": [\n";
    for(size_t i=0;i<entries.size();++i) {
        const auto& e=entries[i];
        stateJson+=L"    {\"path\":\""+jsonEscape(e.path)+L"\",\"existed\":"+(e.existed?L"true":L"false")+L",\"old_sha256\":"+(e.existed?L"\""+e.oldHash+L"\"":L"null")+L",\"new_sha256\":\""+e.hash+L"\"}"+(i+1<entries.size()?L",":L"")+L"\n";
    }
    stateJson+=L"  ]\n}\n";
    if(!writeTextAtomic(state,stateJson)) {
        result=L"Не удалось сохранить состояние установки. Предыдущие файлы восстанавливаются.";
        if(!restoreTransaction()) result+=L" ВНИМАНИЕ: автоматическое восстановление транзакции завершилось ошибкой.";
        return false;
    }
    result=L"Компоненты "+ver+L" установлены поверх "+(upgrading?previousVersion:L"чистого L2Hub")+L". Исходная резервная копия сохранена для ручного отката: "+originalBackup.wstring();
    return true;
}
static bool rollbackComponents(const fs::path& home,std::wstring& result) {
    fs::path server;if(!resolveServer(home,server)){result=L"Не найдена корректная установка High Five.";return false;}
    fs::path state=server/L".l2hub-ai-companions"/L"installed-jars.json";std::wstring raw;
    if(!readText(state,raw)){result=L"Запись установки не найдена — откатывать нечего.";return false;}
    std::wstring rel=jsonString(raw,L"backup");if(rel.empty()||rel.find(L"..")!=std::wstring::npos||fs::path(rel).is_absolute()){result=L"Некорректный путь резервной копии.";return false;}
    fs::path backup=server/L".l2hub-ai-companions"/rel;
    auto blocks=objectBlocks(jsonArray(raw,L"files"));if(blocks.empty()){result=L"Повреждён список файлов установки.";return false;}if(blocks.empty()){result=L"Список файлов пуст.";return false;}
    struct R{std::wstring path,oldHash,newHash;bool existed;};std::vector<R> rs;
    for(auto&b:blocks){R r;r.path=jsonString(b,L"path");r.oldHash=jsonString(b,L"old_sha256");r.newHash=jsonString(b,L"new_sha256");r.existed=b.find(L"\"existed\":true")!=std::wstring::npos;
        if(!safePackagePath(r.path)){result=L"Недопустимый путь в записи установки.";return false;}
        fs::path cur=server/fs::path(r.path),bak=backup/fs::path(r.path);
        if(!fs::is_regular_file(cur)||_wcsicmp(sha256(cur).c_str(),r.newHash.c_str())!=0){result=L"Файл изменён после установки, автоматический откат остановлен: "+r.path;return false;}
        if(r.existed&&(!fs::is_regular_file(bak)||_wcsicmp(sha256(bak).c_str(),r.oldHash.c_str())!=0)){result=L"Резервная копия повреждена: "+r.path;return false;}
        rs.push_back(r);
    }
    std::error_code ec;
    for(auto&r:rs){fs::path cur=server/fs::path(r.path),bak=backup/fs::path(r.path);if(r.existed)fs::copy_file(bak,cur,fs::copy_options::overwrite_existing,ec);else fs::remove(cur,ec);if(ec){result=L"Ошибка восстановления файла: "+r.path;return false;}}
    fs::remove(state,ec);result=L"Откат выполнен. Исходные файлы сервера восстановлены.";return true;
}
static bool loadSettings() {
    std::wstring s;if(!readText(g_base/L"settings.json",s))return true;
    g_home=jsonString(s,L"l2hub_home");return true;
}
static void saveSettings() {
    wchar_t buf[2048]{};GetWindowTextW(g_homeEdit,buf,2048);g_home=buf;
    writeTextAtomic(g_base/L"settings.json",L"{\n  \"l2hub_home\": \""+jsonEscape(g_home)+L"\"\n}\n");
}
static void doComponents();
static bool processRunning(const wchar_t* image) {
    HANDLE snapshot=CreateToolhelp32Snapshot(TH32CS_SNAPPROCESS,0);
    if(snapshot==INVALID_HANDLE_VALUE)return false;
    PROCESSENTRY32W entry{};entry.dwSize=sizeof(entry);bool found=false;
    if(Process32FirstW(snapshot,&entry)){
        do {if(_wcsicmp(entry.szExeFile,image)==0){found=true;break;}} while(Process32NextW(snapshot,&entry));
    }
    CloseHandle(snapshot);return found;
}
static int applySelfUpdateHelper(const std::vector<std::wstring>& args) {
    // args: --apply-update current staged backup pid marker helper
    if(args.size()!=7) return 2;
    const fs::path current=args[1], staged=args[2], backup=args[3], marker=args[5], helper=args[6];
    DWORD pid=0; try { pid=(DWORD)std::stoul(args[4]); } catch(...) { return 2; }
    HANDLE target=OpenProcess(SYNCHRONIZE,FALSE,pid);
    if(target) {
        DWORD wait=WaitForSingleObject(target,30000);
        CloseHandle(target);
        if(wait!=WAIT_OBJECT_0) return 3;
    }
    std::error_code ec;
    fs::remove(marker,ec); ec.clear();
    fs::remove(backup,ec); ec.clear();
    if(!MoveFileExW(current.c_str(),backup.c_str(),MOVEFILE_REPLACE_EXISTING|MOVEFILE_WRITE_THROUGH)) return 4;
    if(!MoveFileExW(staged.c_str(),current.c_str(),MOVEFILE_REPLACE_EXISTING|MOVEFILE_WRITE_THROUGH)) {
        MoveFileExW(backup.c_str(),current.c_str(),MOVEFILE_REPLACE_EXISTING|MOVEFILE_WRITE_THROUGH);
        return 5;
    }
    std::wstring command=L"\""+current.wstring()+L"\" --update-success-marker=\""+marker.wstring()+L"\"";
    STARTUPINFOW si{}; si.cb=sizeof(si); PROCESS_INFORMATION pi{};
    std::vector<wchar_t> mutableCommand(command.begin(),command.end()); mutableCommand.push_back(0);
    if(!CreateProcessW(current.c_str(),mutableCommand.data(),nullptr,nullptr,FALSE,0,nullptr,current.parent_path().c_str(),&si,&pi)) {
        MoveFileExW(current.c_str(),staged.c_str(),MOVEFILE_REPLACE_EXISTING|MOVEFILE_WRITE_THROUGH);
        MoveFileExW(backup.c_str(),current.c_str(),MOVEFILE_REPLACE_EXISTING|MOVEFILE_WRITE_THROUGH);
        return 6;
    }
    CloseHandle(pi.hThread);
    bool confirmed=false;
    for(int i=0;i<40;++i) {
        if(fs::exists(marker)) { confirmed=true; break; }
        if(WaitForSingleObject(pi.hProcess,500)==WAIT_OBJECT_0) break;
    }
    CloseHandle(pi.hProcess);
    if(confirmed) {
        fs::remove(backup,ec);
        MoveFileExW(helper.c_str(),nullptr,MOVEFILE_DELAY_UNTIL_REBOOT);
        return 0;
    }
    logLine(L"Self-update startup confirmation failed; restoring previous executable.");
    MoveFileExW(current.c_str(),staged.c_str(),MOVEFILE_REPLACE_EXISTING|MOVEFILE_WRITE_THROUGH);
    MoveFileExW(backup.c_str(),current.c_str(),MOVEFILE_REPLACE_EXISTING|MOVEFILE_WRITE_THROUGH);
    STARTUPINFOW oldSi{}; oldSi.cb=sizeof(oldSi); PROCESS_INFORMATION oldPi{};
    std::wstring oldCommand=L"\""+current.wstring()+L"\"";
    std::vector<wchar_t> oldMutable(oldCommand.begin(),oldCommand.end()); oldMutable.push_back(0);
    if(CreateProcessW(current.c_str(),oldMutable.data(),nullptr,nullptr,FALSE,0,nullptr,current.parent_path().c_str(),&oldSi,&oldPi)) {
        CloseHandle(oldPi.hThread); CloseHandle(oldPi.hProcess);
    }
    MoveFileExW(helper.c_str(),nullptr,MOVEFILE_DELAY_UNTIL_REBOOT);
    return 7;
}
static bool launchSelfUpdate(const fs::path& staged) {
    fs::path current=g_base/APP_ASSET;
    fs::path helper=g_downloads/(L"Updater-helper-"+std::to_wstring(GetCurrentProcessId())+L".exe");
    fs::path backup=g_downloads/L"Updater.previous.exe";
    fs::path marker=g_downloads/L"update-success.marker";
    std::error_code ec;
    fs::create_directories(g_downloads,ec);
    fs::copy_file(current,helper,fs::copy_options::overwrite_existing,ec);
    if(ec) { logLine(L"Could not stage native update helper: "+std::to_wstring(ec.value())); return false; }
    std::wstring command=L"\""+helper.wstring()+L"\" --apply-update \""+current.wstring()+L"\" \""+staged.wstring()+L"\" \""+backup.wstring()+L"\" "+std::to_wstring(GetCurrentProcessId())+L" \""+marker.wstring()+L"\" \""+helper.wstring()+L"\"";
    STARTUPINFOW si{}; si.cb=sizeof(si); PROCESS_INFORMATION pi{};
    std::vector<wchar_t> mutableCommand(command.begin(),command.end()); mutableCommand.push_back(0);
    if(!CreateProcessW(helper.c_str(),mutableCommand.data(),nullptr,nullptr,FALSE,CREATE_NO_WINDOW,nullptr,g_base.c_str(),&si,&pi)) {
        logLine(L"Could not start native update helper: "+std::to_wstring(GetLastError()));
        fs::remove(helper,ec); return false;
    }
    CloseHandle(pi.hThread); CloseHandle(pi.hProcess);
    PostQuitMessage(0);
    return true;
}
static bool fetchManifest() {
 std::vector<unsigned char>b;if(!httpGet(MANIFEST_URL,b,1024*1024)){setStatus(L"Не удалось связаться с сервером обновлений.",L"Проверьте подключение к GitHub.");return false;}
 g_manifest=widen(std::string((char*)b.data(),b.size()));if(jsonString(g_manifest,L"product")!=PRODUCT){setStatus(L"Ошибка манифеста.",L"Другой продукт.");return false;}return true;
}
static bool checkComponentUpdates() {
 setStatus(L"Проверяю компоненты L2Hub…",L"Проверяется только версия серверных компонентов.");if(!fetchManifest())return false;
 for(auto k:{L"component_version",L"component_url",L"component_sha256"})if(jsonString(g_manifest,k).empty()){setStatus(L"Ошибка манифеста компонентов.",L"Отсутствует обязательное поле.");return false;}
 auto cv=jsonString(g_manifest,L"component_version"),url=jsonString(g_manifest,L"component_url"),hash=jsonString(g_manifest,L"component_sha256");
 if(!validHash(hash)||url.rfind(L"https://",0)!=0){setStatus(L"Ошибка манифеста компонентов.",L"Некорректная HTTPS-ссылка или SHA-256.");return false;}
 wchar_t hb[2048]{};if(g_homeEdit)GetWindowTextW(g_homeEdit,hb,2048);fs::path home=hb,server;std::wstring installed;
 if(!home.empty()&&resolveServer(home,server)){std::wstring st;if(readText(server/L".l2hub-ai-companions"/L"installed-jars.json",st))installed=jsonString(st,L"version");}
 if(installed.empty()||versionNewer(cv,installed))setStatus(L"Доступно обновление компонентов "+cv+L".",L"Нажмите «Скачать и установить». Если сервер запущен, пакет будет скачан, установка — после остановки GameServer и LoginServer.");
 else setStatus(L"Компоненты L2Hub актуальны.",L"Установленная версия: "+installed+L". Программа обновляется отдельно через «Справка» → «О программе».");return true;
}
static bool checkProgramUpdates() {
 setStatus(L"Проверяю обновление программы…",L"Серверные компоненты не изменяются.");if(!fetchManifest())return false;
 for(auto k:{L"app_version",L"app_url",L"app_sha256"})if(jsonString(g_manifest,k).empty()){setStatus(L"Ошибка манифеста программы.",L"Отсутствует обязательное поле.");return false;}
 auto ver=jsonString(g_manifest,L"app_version"),url=jsonString(g_manifest,L"app_url"),hash=jsonString(g_manifest,L"app_sha256");
 if(!validHash(hash)||url.rfind(L"https://",0)!=0){setStatus(L"Ошибка манифеста программы.",L"Некорректная HTTPS-ссылка или SHA-256.");return false;}
 if(!versionNewer(ver,APP_VERSION)){setStatus(L"Программа актуальна.",L"Текущая версия: "+std::wstring(APP_VERSION)+L".");return true;}
 fs::create_directories(g_downloads);setStatus(L"Загружаю обновление программы "+ver+L"…",L"Серверные компоненты не затрагиваются.");fs::path staged=g_downloads/APP_ASSET;
 if(!download(url,hash,staged)||!fs::is_regular_file(staged)||fs::file_size(staged)<100000){setStatus(L"Не удалось обновить программу.",L"Файл не прошёл проверку SHA-256 или размера.");return false;}return launchSelfUpdate(staged);
}
static INT_PTR CALLBACK aboutProc(HWND dlg,UINT msg,WPARAM w,LPARAM) {
    switch(msg) {
    case WM_INITDIALOG:
        SendMessageW(dlg,WM_SETICON,ICON_BIG,(LPARAM)LoadIconW(GetModuleHandleW(nullptr),MAKEINTRESOURCEW(IDI_APP)));
        SetWindowTextW(dlg,L"О программе");
        SetDlgItemTextW(dlg,IDC_ABOUT_TITLE,L"L2Hub AI Companions Updater");
        SetDlgItemTextW(dlg,IDC_ABOUT_AUTHOR,L"Автор: skallistey");
        SetDlgItemTextW(dlg,IDC_ABOUT_REPO,L"github.com/skallistey/L2Hub-AI-Companions");
        SetDlgItemTextW(dlg,IDC_ABOUT_VERSION,(L"Версия "+std::wstring(APP_VERSION)).c_str());
        SetDlgItemTextW(dlg,IDC_ABOUT_CHECK,L"Проверить обновления");
        SetDlgItemTextW(dlg,IDC_ABOUT_CLOSE,L"Закрыть");
        SetDlgItemTextW(dlg,IDC_ABOUT_STATUS,L"");
        return TRUE;
    case WM_COMMAND:
        if(LOWORD(w)==IDC_ABOUT_REPO && HIWORD(w)==STN_CLICKED) {
            ShellExecuteW(dlg,L"open",L"https://github.com/skallistey/L2Hub-AI-Companions",nullptr,nullptr,SW_SHOWNORMAL); return TRUE;
        }
        if(LOWORD(w)==IDC_ABOUT_CHECK) {
            if(g_busy) return TRUE;
            g_busy=true; SetDlgItemTextW(dlg,IDC_ABOUT_STATUS,L"Проверяю обновление программы…");
            try {
                bool ok=checkProgramUpdates();
                g_busy=false;
                if(ok) {
                    auto latest=jsonString(g_manifest,L"app_version");
                    if(!latest.empty() && versionNewer(latest,APP_VERSION)){EndDialog(dlg,IDOK);return TRUE;}
                    SetDlgItemTextW(dlg,IDC_ABOUT_STATUS,L"Установлена последняя версия программы.");
                } else SetDlgItemTextW(dlg,IDC_ABOUT_STATUS,L"Не удалось проверить обновление. Подробности — в updater.log.");
            } catch(const std::exception& e) {
                g_busy=false;
                auto detail=L"Ошибка проверки обновления: "+widen(e.what());
                logLine(detail);
                SetDlgItemTextW(dlg,IDC_ABOUT_STATUS,detail.c_str());
            } catch(...) {
                g_busy=false;
                const wchar_t* detail=L"Неизвестная ошибка проверки обновления. См. updater.log.";
                logLine(detail);
                SetDlgItemTextW(dlg,IDC_ABOUT_STATUS,detail);
            }
            return TRUE;
        }
        if(LOWORD(w)==IDCANCEL || LOWORD(w)==IDC_ABOUT_CLOSE){EndDialog(dlg,IDCANCEL);return TRUE;}
        break;
    }
    return FALSE;
}
static void showAbout(){DialogBoxParamW(GetModuleHandleW(nullptr),MAKEINTRESOURCEW(IDD_ABOUT),g_window,aboutProc,0);}
static void browseHome() {
    auto p=chooseFolder();if(!p.empty()){SetWindowTextW(g_homeEdit,p.c_str());saveSettings();}
}
static void doComponents() {
 logLine(L"========== COMPONENT UPDATE START ==========");
 wchar_t buf[2048]{};GetWindowTextW(g_homeEdit,buf,2048);fs::path home=buf;
 logLine(L"HOME selected: "+home.wstring());
 if(home.empty()||!fs::exists(home)){browseHome();GetWindowTextW(g_homeEdit,buf,2048);home=buf;}if(home.empty()){logLine(L"UPDATE cancelled: HOME is empty");return;}saveSettings();
 if(g_manifest.empty()&&!fetchManifest())return;auto url=jsonString(g_manifest,L"component_url"),hash=jsonString(g_manifest,L"component_sha256"),ver=jsonString(g_manifest,L"component_version");
 if(url.rfind(L"https://",0)!=0||!validHash(hash)||ver.empty()){setStatus(L"Ошибка манифеста компонентов.",L"Нельзя безопасно скачать пакет.");return;}
 fs::create_directories(g_downloads);fs::path zip=g_downloads/L"HighFive-components.zip";bool cached=fs::is_regular_file(zip)&&_wcsicmp(sha256(zip).c_str(),hash.c_str())==0;
 logLine(L"Package version="+ver+L" cached="+(cached?L"yes":L"no"));
 if(!cached){setStatus(L"Скачиваю компоненты "+ver+L"…",L"Загрузка выполняется тихо в L2-AI-Companions-updates.");if(!download(url,hash,zip)){logLine(L"UPDATE stopped: package download or hash verification failed");setStatus(L"Не удалось скачать пакет компонентов.",L"Проверьте updater.log в папке программы.");return;}}
 logLine(L"Package verified: "+zip.wstring());
 if(processRunning(L"GameServer.exe")||processRunning(L"LoginServer.exe")){logLine(L"UPDATE paused: server process is running");setStatus(L"Пакет компонентов скачан и проверен.",L"Остановите GameServer и LoginServer, затем снова нажмите «Скачать и установить». Повторная загрузка не потребуется.");return;}
 setStatus(L"Устанавливаю компоненты "+ver+L"…",L"Сервер остановлен. Создаю резервную копию.");std::wstring result;
 logLine(L"INSTALL begin");
 if(!installComponents(home,zip,result)){logLine(L"Component update failed: "+result);setStatus(L"Установка компонентов остановлена.",result);return;}logLine(L"Installed components "+ver);setStatus(L"Компоненты L2Hub обновлены.",result);
 logLine(L"========== COMPONENT UPDATE END ==========");
}
static void doRollback() {
    wchar_t buf[2048]{};GetWindowTextW(g_homeEdit,buf,2048);fs::path home=buf;
    if(home.empty()||!fs::exists(home)){browseHome();GetWindowTextW(g_homeEdit,buf,2048);home=buf;}
    if(home.empty())return;saveSettings();
    if(MessageBoxW(g_window,L"Сервер должен быть полностью остановлен. Выполнить проверку и откат компонентов?",PRODUCT,MB_YESNO|MB_ICONWARNING)!=IDYES)return;
    std::wstring result;if(!rollbackComponents(home,result)){MessageBoxW(g_window,result.c_str(),PRODUCT,MB_ICONERROR);return;}
    setStatus(L"Откат завершён.",result);MessageBoxW(g_window,result.c_str(),PRODUCT,MB_ICONINFORMATION);
}
static LRESULT CALLBACK wndProc(HWND h,UINT m,WPARAM w,LPARAM l) {
    switch(m){
    case WM_CREATE:{
        HFONT font=(HFONT)GetStockObject(DEFAULT_GUI_FONT);
        auto add=[&](const wchar_t* cls,const wchar_t* txt,DWORD style,int x,int y,int cx,int cy,int id){HWND c=CreateWindowExW(0,cls,txt,WS_CHILD|WS_VISIBLE|style,x,y,cx,cy,h,(HMENU)(INT_PTR)id,GetModuleHandleW(nullptr),nullptr);SendMessageW(c,WM_SETFONT,(WPARAM)font,TRUE);return c;};
        add(L"STATIC",L"L2Hub AI Companions",SS_LEFT,20,16,600,30,1);
        g_statusLabel=add(L"STATIC",L"Нативный C++ updater — запуск без Python",SS_LEFT,20,54,620,36,2);
        add(L"STATIC",L"Папка данных L2Hub (HOME)",SS_LEFT,20,106,620,20,3);
        g_homeEdit=add(L"EDIT",L"",WS_BORDER|ES_AUTOHSCROLL,20,130,500,27,4);
        add(L"BUTTON",L"Обзор…",BS_PUSHBUTTON,530,130,100,27,5);
        add(L"BUTTON",L"Проверить обновления компонентов",BS_PUSHBUTTON,20,178,220,32,6);
        add(L"BUTTON",L"Скачать и установить",BS_PUSHBUTTON,250,178,180,32,7);
        add(L"BUTTON",L"Откатить к оригиналу",BS_PUSHBUTTON,440,178,190,32,8);
        g_progress=add(PROGRESS_CLASSW,L"",0,20,228,610,16,9);SendMessageW(g_progress,PBM_SETRANGE,0,MAKELPARAM(0,100));
        g_detailsLabel=add(L"STATIC",L"Здесь проверяются только компоненты L2Hub. Обновление программы: «Справка» → «О программе». Откат возвращает оригинальные файлы L2Hub.",SS_LEFT,20,258,610,60,10);
        add(L"STATIC",L"Нативная сборка C++ • WinHTTP • SHA-256 • без Python и PowerShell",SS_LEFT,20,340,610,20,11);
        loadSettings();SetWindowTextW(g_homeEdit,g_home.c_str());HMENU bar=CreateMenu(),help=CreatePopupMenu();AppendMenuW(help,MF_STRING,20,L"О программе");AppendMenuW(bar,MF_POPUP,(UINT_PTR)help,L"Справка");SetMenu(h,bar);return 0;}
    
    case WM_COMMAND:
        try {
            if(LOWORD(w)==5)browseHome();
            else if(LOWORD(w)==6){if(!g_busy){g_busy=true;checkComponentUpdates();g_busy=false;}}
            else if(LOWORD(w)==7){if(!g_busy){g_busy=true;doComponents();g_busy=false;}}
            else if(LOWORD(w)==8){if(!g_busy){g_busy=true;doRollback();g_busy=false;}}
            else if(LOWORD(w)==20){showAbout();}
        } catch(const std::exception& e) {
            g_busy=false;
            std::wstring detail=L"Необработанная ошибка операции: "+widen(e.what());
            logLine(detail);
            setStatus(L"Операция прервана с ошибкой.",detail+L". Окно updater оставлено открытым; файлы не следует считать обновлёнными.");
            MessageBoxW(g_window,detail.c_str(),PRODUCT,MB_ICONERROR);
        } catch(...) {
            g_busy=false;
            const std::wstring detail=L"Неизвестная системная ошибка во время операции обновления.";
            logLine(detail);
            setStatus(L"Операция прервана с ошибкой.",detail+L" Подробности: updater.log.");
            MessageBoxW(g_window,detail.c_str(),PRODUCT,MB_ICONERROR);
        }
        return 0;
    case WM_DESTROY:PostQuitMessage(0);return 0;
    }
    return DefWindowProcW(h,m,w,l);
}
static int runSelfTest() {
    const std::wstring sample = LR"json({
        "product":"L2Hub AI Companions",
        "version":"0.5.2-alpha",
        "escaped":"path\"part",
        "files":[
            {"path":"libs/GameServer.jar","size":12345,"existed":true,"nested":{"ok":true}}
        ]
    })json";
    if(jsonString(sample,L"product")!=L"L2Hub AI Companions") return 10;
    if(jsonString(sample,L"version")!=L"0.5.2-alpha") return 11;
    if(jsonString(sample,L"escaped")!=L"path\"part") return 12;
    const auto array=jsonArray(sample,L"files");
    const auto blocks=objectBlocks(array);
    if(blocks.size()!=1) return 13;
    if(jsonString(blocks[0],L"path")!=L"libs/GameServer.jar") return 14;
    if(jsonUnsigned(blocks[0],L"size")!=12345) return 15;
    if(!jsonTrue(blocks[0],L"existed")) return 16;
    if(!validHash(std::wstring(64,L'a'))) return 17;
    if(!versionNewer(L"0.5.2-alpha",L"0.5.1-alpha")) return 18;
    if(!safePackagePath(L"web/companion-control/index.html")) return 19;
    if(!safePackagePath(L"web/companion-control/icons/accessary_demon_circlet_i00.webp")) return 20;
    if(safePackagePath(L"web/other/index.html")) return 21;
    if(safePackagePath(L"web/companion-control/../outside.txt")) return 22;
    if(!safePackagePath(L"web\\companion-control\\index.html")) return 23;
    if(safePackagePath(L"C:\\outside.txt")) return 24;
    if(safePackagePath(L"web/companion-control/")) return 25;
    return 0;
}
int WINAPI wWinMain(HINSTANCE inst,HINSTANCE, PWSTR cmd,int show) {
    DWORD n=0;
    std::wstring exe(32768,L'\0');n=GetModuleFileNameW(nullptr,exe.data(),(DWORD)exe.size());exe.resize(n);g_base=fs::path(exe).parent_path();g_downloads=g_base/L"L2-AI-Companions-updates";SetUnhandledExceptionFilter(updaterCrashHandler);logLine(L"Updater start version "+std::wstring(APP_VERSION)+L" exe="+g_base.wstring());
    if(cmd && wcsstr(cmd,L"--self-test")) return runSelfTest();
    if(cmd && wcsstr(cmd,L"--apply-update")) {
        int argc=0; LPWSTR* argv=CommandLineToArgvW(GetCommandLineW(),&argc);
        std::vector<std::wstring> args;
        for(int i=1;i<argc;++i) args.emplace_back(argv[i]);
        if(argv) LocalFree(argv);
        return applySelfUpdateHelper(args);
    }
    INITCOMMONCONTROLSEX ic{sizeof(ic),ICC_PROGRESS_CLASS};InitCommonControlsEx(&ic);
    WNDCLASSEXW wc{};wc.cbSize=sizeof(wc);wc.lpfnWndProc=wndProc;wc.hInstance=inst;wc.lpszClassName=L"L2HubNativeUpdater";wc.hCursor=LoadCursorW(nullptr,IDC_ARROW);wc.hIcon=LoadIconW(inst,MAKEINTRESOURCEW(101));wc.hIconSm=wc.hIcon;wc.hbrBackground=(HBRUSH)(COLOR_WINDOW+1);if(!RegisterClassExW(&wc))return 2;
    g_window=CreateWindowExW(0,wc.lpszClassName,PRODUCT,WS_OVERLAPPED|WS_CAPTION|WS_SYSMENU|WS_MINIMIZEBOX,CW_USEDEFAULT,CW_USEDEFAULT,680,420,nullptr,nullptr,inst,nullptr);
    if(!g_window)return 2;ShowWindow(g_window,show);UpdateWindow(g_window);
    if(cmd && wcsstr(cmd,L"--update-success-marker=")) {
        std::wstring markerArg=cmd;
        const std::wstring prefix=L"--update-success-marker=";
        size_t p=markerArg.find(prefix);
        if(p!=std::wstring::npos) {
            std::wstring marker=markerArg.substr(p+prefix.size());
            if(marker.size()>=2 && marker.front()==L'\"' && marker.back()==L'\"') marker=marker.substr(1,marker.size()-2);
            std::ofstream confirmed(marker,std::ios::binary|std::ios::trunc);
            confirmed<<"ok";
        }
    }
    MSG msg;while(GetMessageW(&msg,nullptr,0,0)>0){TranslateMessage(&msg);DispatchMessageW(&msg);}return (int)msg.wParam;
}
