#!/data/data/com.termux/files/usr/bin/bash
set -e
export HOME=/data/data/com.termux/files/home
export PATH=/data/data/com.termux/files/usr/bin:$PATH
export LD_LIBRARY_PATH=/data/data/com.termux/files/usr/lib
export PREFIX=/data/data/com.termux/files/usr

cd $HOME
if [ ! -d "llama.cpp" ]; then
    echo "Cloning llama.cpp..."
    git clone --depth 1 https://github.com/ggml-org/llama.cpp
fi

cd llama.cpp
# Build Profiles:
# 1. CPU Mode (Default): Pure Kryo 585 Gold/Prime affinity
# 2. Adreno OpenCL GPU Mode: Offload matrix multiplication to Adreno 650
USE_OPENCL="${1:-cpu}"

if [ "$USE_OPENCL" = "opencl" ]; then
    echo "Configuring with Qualcomm Adreno OpenCL GPU kernels..."
    cmake -B build -G Ninja \
      -DCMAKE_BUILD_TYPE=Release \
      -DGGML_OPENCL=ON \
      -DGGML_OPENCL_USE_ADRENO_KERNELS=ON \
      -DOpenCL_LIBRARY=/vendor/lib64/libOpenCL.so \
      -DGGML_OPENMP=OFF \
      -DGGML_RPC=OFF
else
    echo "Configuring with CMake and Ninja (Pure CPU Mode + Arm KleidiAI)..."
    cmake -B build -G Ninja \
      -DCMAKE_BUILD_TYPE=Release \
      -DGGML_CPU_KLEIDIAI=ON \
      -DGGML_NATIVE=ON \
      -DGGML_OPENMP=OFF \
      -DGGML_RPC=OFF \
      -DLLAMA_BUILD_UI=OFF \
      -DLLAMA_USE_PREBUILT_UI=OFF \
      -DLLAMA_BUILD_TESTS=OFF
fi

echo "Building binaries..."
rm -rf build/tools/ui/dist
cmake --build build --target llama-server llama-bench -j4
echo "Build finished successfully!"
ls -lh build/bin/llama-server build/bin/llama-bench