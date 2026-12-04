@file:OptIn(ExperimentalSerializationApi::class, SealedSerializationApi::class)

package com.aitorgf.threekt.serializers.cbor

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.SealedSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind

/**
 * Descriptor computed on first use, for elements of [CborNodeSerializer] that hold nodes themselves. A
 * recursive descriptor cannot be built eagerly; kotlinx.serialization defers `JsonElement` the same way.
 */
internal class DeferredDescriptor(compute: () -> SerialDescriptor) : SerialDescriptor {
    private val original by lazy(compute)

    override val serialName: String get() = original.serialName
    override val kind: SerialKind get() = original.kind
    override val elementsCount: Int get() = original.elementsCount

    override fun getElementName(index: Int): String = original.getElementName(index)
    override fun getElementIndex(name: String): Int = original.getElementIndex(name)
    override fun getElementAnnotations(index: Int): List<Annotation> = original.getElementAnnotations(index)
    override fun getElementDescriptor(index: Int): SerialDescriptor = original.getElementDescriptor(index)
    override fun isElementOptional(index: Int): Boolean = original.isElementOptional(index)
}
