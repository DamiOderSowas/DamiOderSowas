#include "e2/Json.h"

#include <cmath>
#include <cstdio>
#include <cstdlib>

namespace e2 {

namespace {
const Json& nullJson() {
    static const Json j;
    return j;
}
}  // namespace

const Json& Json::operator[](size_t i) const {
    if (type_ != Array || i >= arr_.size()) return nullJson();
    return arr_[i];
}

const Json& Json::operator[](const std::string& key) const {
    if (type_ != Object) return nullJson();
    auto it = obj_.find(key);
    return it == obj_.end() ? nullJson() : it->second;
}

class JsonParser {
public:
    explicit JsonParser(const std::string& s) : s_(s) {}
    bool ok = true;
    std::string err;
    Json value() {
        ws();
        if (i_ >= s_.size()) return fail("unexpected end");
        const char c = s_[i_];
        if (c == '{') return object();
        if (c == '[') return array();
        if (c == '"') return Json::string(string());
        if (c == 't' && s_.compare(i_, 4, "true") == 0) { i_ += 4; return Json::boolean_(true); }
        if (c == 'f' && s_.compare(i_, 5, "false") == 0) { i_ += 5; return Json::boolean_(false); }
        if (c == 'n' && s_.compare(i_, 4, "null") == 0) { i_ += 4; return Json(); }
        if (c == '-' || (c >= '0' && c <= '9')) {
            char* end = nullptr;
            const double v = std::strtod(s_.c_str() + i_, &end);
            i_ = static_cast<size_t>(end - s_.c_str());
            return Json::number(v);
        }
        return fail("unexpected character");
    }
    void ws() { while (i_ < s_.size() && (s_[i_] == ' ' || s_[i_] == '\n' || s_[i_] == '\r' || s_[i_] == '\t')) ++i_; }
    size_t pos() const { return i_; }

private:
    Json fail(const char* m) {
        if (ok) { ok = false; err = std::string(m) + " at " + std::to_string(i_); }
        i_ = s_.size();
        return Json();
    }
    std::string string() {
        std::string out;
        ++i_;  // opening quote
        while (i_ < s_.size() && s_[i_] != '"') {
            char c = s_[i_++];
            if (c == '\\' && i_ < s_.size()) {
                const char e = s_[i_++];
                switch (e) {
                    case 'n': out += '\n'; break;
                    case 't': out += '\t'; break;
                    case 'r': out += '\r'; break;
                    case 'b': out += '\b'; break;
                    case 'f': out += '\f'; break;
                    case 'u': {
                        unsigned cp = static_cast<unsigned>(std::strtoul(s_.substr(i_, 4).c_str(), nullptr, 16));
                        i_ += 4;
                        if (cp < 0x80) out += static_cast<char>(cp);
                        else if (cp < 0x800) { out += static_cast<char>(0xC0 | (cp >> 6)); out += static_cast<char>(0x80 | (cp & 0x3F)); }
                        else { out += static_cast<char>(0xE0 | (cp >> 12)); out += static_cast<char>(0x80 | ((cp >> 6) & 0x3F)); out += static_cast<char>(0x80 | (cp & 0x3F)); }
                        break;
                    }
                    default: out += e;
                }
            } else {
                out += c;
            }
        }
        if (i_ >= s_.size()) { fail("unterminated string"); return out; }
        ++i_;
        return out;
    }
    Json array() {
        Json a = Json::array();
        ++i_;
        ws();
        if (i_ < s_.size() && s_[i_] == ']') { ++i_; return a; }
        while (ok) {
            a.push(value());
            ws();
            if (i_ < s_.size() && s_[i_] == ',') { ++i_; continue; }
            if (i_ < s_.size() && s_[i_] == ']') { ++i_; break; }
            return fail("expected , or ]");
        }
        return a;
    }
    Json object() {
        Json o = Json::object();
        ++i_;
        ws();
        if (i_ < s_.size() && s_[i_] == '}') { ++i_; return o; }
        while (ok) {
            ws();
            if (i_ >= s_.size() || s_[i_] != '"') return fail("expected key");
            std::string k = string();
            ws();
            if (i_ >= s_.size() || s_[i_] != ':') return fail("expected :");
            ++i_;
            o.set(k, value());
            ws();
            if (i_ < s_.size() && s_[i_] == ',') { ++i_; continue; }
            if (i_ < s_.size() && s_[i_] == '}') { ++i_; break; }
            return fail("expected , or }");
        }
        return o;
    }
    const std::string& s_;
    size_t i_ = 0;
};

Json Json::parse(const std::string& text, std::string* error) {
    JsonParser p(text);
    Json j = p.value();
    p.ws();
    if (p.ok && p.pos() != text.size()) { p.ok = false; p.err = "trailing characters"; }
    if (!p.ok) {
        if (error) *error = p.err;
        return Json();
    }
    return j;
}

static void dumpStr(std::string& out, const std::string& s) {
    out += '"';
    for (char c : s) {
        switch (c) {
            case '"': out += "\\\""; break;
            case '\\': out += "\\\\"; break;
            case '\n': out += "\\n"; break;
            case '\t': out += "\\t"; break;
            default:
                if (static_cast<unsigned char>(c) < 0x20) { char b[8]; std::snprintf(b, sizeof b, "\\u%04x", c); out += b; }
                else out += c;
        }
    }
    out += '"';
}

static void dumpRec(std::string& out, const Json& j) {
    switch (j.type()) {
        case Json::Null: out += "null"; break;
        case Json::Bool: out += j.boolean() ? "true" : "false"; break;
        case Json::Number: {
            const double v = j.num();
            char b[32];
            if (std::fabs(v - std::round(v)) < 1e-9 && std::fabs(v) < 1e15) std::snprintf(b, sizeof b, "%lld", static_cast<long long>(std::llround(v)));
            else std::snprintf(b, sizeof b, "%.6g", v);
            out += b;
            break;
        }
        case Json::String: dumpStr(out, j.str()); break;
        case Json::Array: {
            out += '[';
            bool first = true;
            for (const auto& e : j.elements()) { if (!first) out += ','; first = false; dumpRec(out, e); }
            out += ']';
            break;
        }
        case Json::Object: {
            out += '{';
            bool first = true;
            for (const auto& kv : j.items()) {
                if (!first) out += ',';
                first = false;
                dumpStr(out, kv.first);
                out += ':';
                dumpRec(out, kv.second);
            }
            out += '}';
            break;
        }
    }
}

std::string Json::dump() const {
    std::string out;
    dumpRec(out, *this);
    return out;
}

}  // namespace e2
