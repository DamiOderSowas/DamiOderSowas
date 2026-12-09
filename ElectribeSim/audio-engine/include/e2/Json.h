// Minimal JSON DOM parser/writer (no exceptions; used off the audio thread only).
#pragma once

#include <map>
#include <memory>
#include <string>
#include <vector>

namespace e2 {

class Json {
public:
    enum Type { Null, Bool, Number, String, Array, Object };
    Json() = default;
    static Json parse(const std::string& text, std::string* error = nullptr);

    Type type() const { return type_; }
    bool isNull() const { return type_ == Null; }
    bool isObject() const { return type_ == Object; }
    bool isArray() const { return type_ == Array; }
    bool isNumber() const { return type_ == Number; }
    bool isString() const { return type_ == String; }

    double num(double def = 0.0) const { return type_ == Number ? num_ : (type_ == Bool ? (b_ ? 1.0 : 0.0) : def); }
    int integer(int def = 0) const { return type_ == Number || type_ == Bool ? static_cast<int>(num(def)) : def; }
    bool boolean(bool def = false) const { return type_ == Bool ? b_ : (type_ == Number ? num_ != 0.0 : def); }
    const std::string& str() const { return str_; }
    size_t size() const { return type_ == Array ? arr_.size() : (type_ == Object ? obj_.size() : 0); }
    const Json& operator[](size_t i) const;
    const Json& operator[](const std::string& key) const;
    bool has(const std::string& key) const { return type_ == Object && obj_.count(key) > 0; }
    const std::map<std::string, Json>& items() const { return obj_; }
    const std::vector<Json>& elements() const { return arr_; }

    // builders
    static Json number(double v) { Json j; j.type_ = Number; j.num_ = v; return j; }
    static Json string(const std::string& s) { Json j; j.type_ = String; j.str_ = s; return j; }
    static Json boolean_(bool b) { Json j; j.type_ = Bool; j.b_ = b; return j; }
    static Json array() { Json j; j.type_ = Array; return j; }
    static Json object() { Json j; j.type_ = Object; return j; }
    void push(Json v) { arr_.push_back(std::move(v)); }
    void set(const std::string& k, Json v) { obj_[k] = std::move(v); }
    std::string dump() const;

private:
    friend class JsonParser;
    Type type_ = Null;
    double num_ = 0.0;
    bool b_ = false;
    std::string str_;
    std::vector<Json> arr_;
    std::map<std::string, Json> obj_;
};

}  // namespace e2
