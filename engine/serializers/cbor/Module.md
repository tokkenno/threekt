# Module threekt-serializers-cbor

`CborSerializer` implements the core `Serializer` interface for CBOR (RFC 8949) with
`kotlinx-serialization-cbor`. It writes the tree of `SerializedNode`s that engine objects return from
`serialize()` as CBOR bytes, or as their hexadecimal text, and reads them back into a tree for
`deserialize()`, without code for each engine class. Unlike JSON it keeps NaN, the infinities and the type
of every array.

npm: `threekt/serializers-cbor`. Gradle: `:engine:serializers:cbor`.
