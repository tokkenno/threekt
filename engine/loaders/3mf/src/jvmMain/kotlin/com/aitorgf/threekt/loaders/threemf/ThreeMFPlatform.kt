package com.aitorgf.threekt.loaders.threemf

import org.w3c.dom.Element
import org.xml.sax.InputSource
import org.xml.sax.SAXParseException
import org.xml.sax.helpers.DefaultHandler
import java.io.StringReader
import javax.xml.parsers.DocumentBuilderFactory

internal actual fun parseThreeMFXml(text: String): ThreeMFXmlElement {
    val factory = DocumentBuilderFactory.newInstance()
    factory.isNamespaceAware = true
    factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    val builder = factory.newDocumentBuilder()
    builder.setErrorHandler(object : DefaultHandler() {
        override fun error(exception: SAXParseException) { throw exception }
        override fun fatalError(exception: SAXParseException) { throw exception }
    })
    val root = builder.parse(InputSource(StringReader(text))).documentElement
    return JvmThreeMFXmlElement(root)
}

private class JvmThreeMFXmlElement(private val element: Element) : ThreeMFXmlElement {
    override val name: String get() = element.localName
    override val namespace: String? get() = element.namespaceURI
    override fun attribute(name: String): String? = element.getAttributeNode(name)?.value
    override fun attribute(namespace: String, name: String): String? = element.getAttributeNodeNS(namespace, name)?.value
    override fun lookupPrefix(namespace: String): String? = element.lookupPrefix(namespace)
    override fun children(): List<ThreeMFXmlElement> = buildList {
        val nodes = element.childNodes
        for (index in 0 until nodes.length) {
            val node = nodes.item(index)
            if (node is Element) add(JvmThreeMFXmlElement(node))
        }
    }
}
