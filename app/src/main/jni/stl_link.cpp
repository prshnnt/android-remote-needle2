// Forces ndk-build to link the C++ STL (c++_static) required by libcactus.a.
extern "C" void needle_jni_stl_anchor(void) {}
