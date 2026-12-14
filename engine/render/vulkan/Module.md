# Module threekt-render-vulkan

The Vulkan renderer for the JVM: `VulkanRenderer` and its support classes. The renderer keeps its logic in
common code and draws through `VulkanContext`, which `LwjglVulkanContext` implements on the JVM with LWJGL,
compiling its GLSL 4.50 shaders to SPIR-V with shaderc. Browsers have no Vulkan, so the JS target has no
context and the module is not part of the npm package.

Gradle: `:engine:render:vulkan`. The tests prefer Mesa's lavapipe; run them on another device with
`./gradlew :engine:render:vulkan:jvmTest -Pthreekt.vulkan.device=<part of its name>`.
