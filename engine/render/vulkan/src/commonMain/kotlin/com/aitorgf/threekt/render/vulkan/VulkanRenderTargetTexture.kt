package com.aitorgf.threekt.render.vulkan

import com.aitorgf.threekt.math.color.ColorSpace
import com.aitorgf.threekt.textures.Texture
import com.aitorgf.threekt.textures.TextureDataType
import com.aitorgf.threekt.textures.TextureFilter

/**
 * The color or [depth] attachment of [target] as a texture, as `RenderTargetTexture` in the WebGL renderer.
 * Its pixels live on the GPU, so it has no image and is never uploaded.
 */
internal class VulkanRenderTargetTexture(val target: VulkanRenderTarget, val depth: Boolean) : Texture() {
    init {
        colorSpace = ColorSpace.None
        flipY = false
        generateMipmaps = false
        minFilter = if (depth || target.type == TextureDataType.Float) TextureFilter.Nearest else TextureFilter.Linear
        magFilter = minFilter
    }
}
