package com.aitorgf.threekt.loaders.threemf

import com.aitorgf.threekt.materials.MeshPhongMaterial
import com.aitorgf.threekt.objects.InstancedMesh
import com.aitorgf.threekt.objects.Mesh
import kotlin.io.encoding.Base64
import kotlin.test.*

class ThreeMFLoaderTest {
    @Test
    fun loadsRelatedModelPartsAndClonesTransformedBuildItems() {
        val root = ThreeMFLoader().parse(Base64.decode(model))
        assertEquals(2, root.children.size)
        val first = root.children[0]
        val second = root.children[1]
        assertEquals("assembly", first.name)
        assertEquals(3.0, first.position.y)
        assertEquals(0.0, second.position.y)
        val component = first.children.single()
        assertEquals(2.0, component.position.x)
        assertEquals("triangle", component.name)
        val mesh = component.children.first() as Mesh
        val copy = second.children.single().children.first() as Mesh
        assertNotSame(mesh, copy)
        assertSame(mesh.geometry, copy.geometry)
        assertTrue((mesh.material as MeshPhongMaterial).vertexColors)
        val color = checkNotNull(mesh.geometry.getAttribute("color"))
        assertEquals(1.0, color.getX(0))
        assertEquals(1.0, color.getY(1))
        assertEquals(1.0, color.getZ(2))
        assertEquals(listOf(1, 2), component.children.filterIsInstance<InstancedMesh>().map { it.count })
    }

    @Test
    fun appliesNamespaceExtensionsBeforeBuildingGeometry() {
        val loader = ThreeMFLoader()
        var calls = 0
        loader.addExtension(ThreeMFExtension("http://schemas.microsoft.com/3dmanufacturing/material/2015/02") { xml, prefix, mesh ->
            assertEquals("m", prefix)
            assertTrue(xml.contains("<m:colorgroup"))
            mesh.vertices[0] = 4f
            calls++
        })
        val root = loader.parse(Base64.decode(model))
        val mesh = root.children.first().children.single().children.first() as Mesh
        assertEquals(4.0, mesh.geometry.getAttribute("position")!!.getX(0))
        assertEquals(1, calls)
    }

    @Test
    fun rejectsATruncatedArchive() {
        val bytes = Base64.decode(model)
        assertFailsWith<IllegalArgumentException> { ThreeMFLoader().parse(bytes.copyOf(bytes.size - 8)) }
    }

    private companion object {
        // Stored relationships and deflated model parts, with independently scoped object IDs.
        const val model =
            "UEsDBBQAAAAAAK0shl39MYVPlAAAAJQAAAALAAAAX3JlbHMvLnJlbHM8UmVsYXRpb25zaGlwcz48UmVsYXRpb25zaGlwIElkPSJy" +
            "ZWwxIiBUYXJnZXQ9Ii8zRC9NYWluLm1vZGVsIiBUeXBlPSJodHRwOi8vc2NoZW1hcy5taWNyb3NvZnQuY29tLzNkbWFudWZhY3R1" +
            "cmluZy8yMDEzLzAxLzNkbW9kZWwiLz48L1JlbGF0aW9uc2hpcHM+UEsDBBQAAAAIAK0shl3EqXVl2QAAAKwBAAANAAAAM0QvTWFp" +
            "bi5tb2RlbJWPTWrEMAxG93MK4wNE+aFdBMeruUFP4DhO4xJZxlKgc/thksBMKRSKFtLme++TQZrCqr5xTTzoRST3AOyXgI4rjL4Q" +
            "0yyVJ4RuQpe22XnZSkyf4KkEaOvmDepWH4Q+/5ORC02bl0jpJL1rezElMG3FB7aGxq/gRcVp0I1WyWEYtGMOOK43bY0nzJRCEn65" +
            "1RE6M7nPTpZBQ3eF7IowfCwuh2p/XCspLvFMBQfdqHqf524fW4M18CqCg28NPItezLjFdbImSsCfBf401Ko7DL9yD+vJhL2rvQNQ" +
            "SwMEFAAAAAgArSyGXQPClug1AQAA4AIAABQAAAAzRC9wYXJ0cy9TaGFwZS5tb2RlbJWS3W6EIBCF730KQu8XdNM0Mci7II5Kw48B" +
            "NLZP3wBd1+3Pxd5MBj/nnOMgM24AjXajbejwHOPSEhLkDEaEi1HSu+DGeJHOkOtghF1HIePqlZ2IdB5IQ+tXQhtcFFrzpIYREbwS" +
            "+qdO/6ROD8JoEaOSOdJbkuIV8xDc6iUEzkwrnXZ+8m5dkBo63ODjIcq1wy/jSCmlmPwmlCb2N0ksEXL24BVz/TvImM1qjKww0OHo" +
            "lbCTBoyWEgItyg6wd5imPBBmzjbw6UNC6WBHmaKPXD9TJWdU/4/KVH1H5NCu2C1K4EeLtjoPbU2e2q4lYTkt+ZRE7pMV69vT7pEX" +
            "g1pDh+mlxkiKpcNhmcEDRkZZDXaKc4H8ezDcmkfr5HK8QB48eMVI2RMpC+aMnO65X5Ue8mWkH5t/AVBLAQIUAxQAAAAAAK0shl39" +
            "MYVPlAAAAJQAAAALAAAAAAAAAAAAAACAAQAAAABfcmVscy8ucmVsc1BLAQIUAxQAAAAIAK0shl3EqXVl2QAAAKwBAAANAAAAAAAA" +
            "AAAAAACAAb0AAAAzRC9NYWluLm1vZGVsUEsBAhQDFAAAAAgArSyGXQPClug1AQAA4AIAABQAAAAAAAAAAAAAAIABwQEAADNEL3Bh" +
            "cnRzL1NoYXBlLm1vZGVsUEsFBgAAAAADAAMAtgAAACgDAAAAAA=="
    }
}
