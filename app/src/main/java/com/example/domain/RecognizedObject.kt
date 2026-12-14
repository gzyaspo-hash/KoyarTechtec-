package com.example.domain

data class BoundingBox2D(
    val yMin: Float,
    val xMin: Float,
    val yMax: Float,
    val xMax: Float
)

data class RecognizedObject(
    val id: String,
    val name: String,
    val category: String,
    val confidence: Int,
    val summary: String,
    val attributes: List<String>,
    val box: BoundingBox2D?
)

data class VisionAnalysisResult(
    val sceneCaption: String,
    val objects: List<RecognizedObject>
)
