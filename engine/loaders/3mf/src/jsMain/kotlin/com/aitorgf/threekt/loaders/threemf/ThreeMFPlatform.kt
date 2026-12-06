package com.aitorgf.threekt.loaders.threemf


internal actual fun parseThreeMFXml(text: String): ThreeMFXmlElement {
    val parser = js("new DOMParser()")
    val root = parser.parseFromString(text, "application/xml").documentElement
    require(root.localName != "parsererror") { "ThreeMFLoader: Invalid XML part." }
    return BrowserThreeMFXmlElement(root)
}

private class BrowserThreeMFXmlElement(private val element: dynamic) : ThreeMFXmlElement {
    override val name: String get() = element.localName
    override val namespace: String? get() = element.namespaceURI
    override fun attribute(name: String): String? = element.getAttribute(name)
    override fun attribute(namespace: String, name: String): String? = element.getAttributeNS(namespace, name)
    override fun lookupPrefix(namespace: String): String? = element.lookupPrefix(namespace)
    override fun children(): List<ThreeMFXmlElement> {
        val children = element.children
        return List(children.length as Int) { BrowserThreeMFXmlElement(children.item(it)) }
    }
}
