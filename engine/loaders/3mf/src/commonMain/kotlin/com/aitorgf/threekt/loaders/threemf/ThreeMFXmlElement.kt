package com.aitorgf.threekt.loaders.threemf

/** Minimal namespace-aware XML view shared by the 3MF parser. */
internal interface ThreeMFXmlElement {
    val name: String
    val namespace: String?
    fun attribute(name: String): String?
    fun attribute(namespace: String, name: String): String?
    fun lookupPrefix(namespace: String): String?
    fun children(): List<ThreeMFXmlElement>

    fun child(name: String): ThreeMFXmlElement? = children().firstOrNull { it.name == name }
    fun children(name: String): List<ThreeMFXmlElement> = children().filter { it.name == name }
}
