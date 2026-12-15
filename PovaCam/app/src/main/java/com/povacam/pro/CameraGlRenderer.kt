package com.povacam.pro

import android.graphics.SurfaceTexture
import android.opengl.GLES11Ext
import android.opengl.GLES31
import android.opengl.GLSurfaceView
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class CameraGlRenderer(
    private val onSurfaceTextureReady: (SurfaceTexture) -> Unit
) : GLSurfaceView.Renderer {

    @Volatile
    var activeProfile: ColorProfile = ColorProfile.LEICA_CLASSIC

    @Volatile
    var focusPeakingEnabled: Boolean = false

    @Volatile
    var zebraEnabled: Boolean = false

    @Volatile
    var isFrontCamera: Boolean = false

    private var program = 0
    private var oesTextureId = 0
    private var surfaceTexture: SurfaceTexture? = null
    private val stMatrix = FloatArray(16)

    private var uStMatrixLoc = 0
    private var uProfileLoc = 0
    private var uContrastLoc = 0
    private var uSaturationLoc = 0
    private var uWarmthLoc = 0
    private var uPeakingLoc = 0
    private var uZebraLoc = 0
    private var uMirrorLoc = 0
    private var uScaleLoc = 0

    @Volatile private var previewWidth = 1920
    @Volatile private var previewHeight = 1080
    private var viewWidth = 1080
    private var viewHeight = 2232

    fun setPreviewSize(w: Int, h: Int) {
        previewWidth = w
        previewHeight = h
    }

    private val quadVertices: FloatBuffer = ByteBuffer.allocateDirect(4 * 4 * 4)
        .order(ByteOrder.nativeOrder())
        .asFloatBuffer()
        .apply {
            put(
                floatArrayOf(
                    -1f, -1f, 0f, 0f,
                     1f, -1f, 1f, 0f,
                    -1f,  1f, 0f, 1f,
                     1f,  1f, 1f, 1f
                )
            )
            position(0)
        }

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        if (program != 0) {
            GLES31.glDeleteProgram(program)
            program = 0
        }
        if (oesTextureId != 0) {
            GLES31.glDeleteTextures(1, intArrayOf(oesTextureId), 0)
            oesTextureId = 0
        }
        program = buildProgram(VERTEX_SHADER, FRAGMENT_SHADER)
        uStMatrixLoc = GLES31.glGetUniformLocation(program, "uStMatrix")
        uProfileLoc = GLES31.glGetUniformLocation(program, "uProfile")
        uContrastLoc = GLES31.glGetUniformLocation(program, "uContrast")
        uSaturationLoc = GLES31.glGetUniformLocation(program, "uSaturation")
        uWarmthLoc = GLES31.glGetUniformLocation(program, "uWarmth")
        uPeakingLoc = GLES31.glGetUniformLocation(program, "uPeaking")
        uZebraLoc = GLES31.glGetUniformLocation(program, "uZebra")
        uMirrorLoc = GLES31.glGetUniformLocation(program, "uMirror")
        uScaleLoc = GLES31.glGetUniformLocation(program, "uScale")

        val tex = IntArray(1)
        GLES31.glGenTextures(1, tex, 0)
        oesTextureId = tex[0]
        GLES31.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)
        GLES31.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES31.GL_TEXTURE_MIN_FILTER, GLES31.GL_LINEAR)
        GLES31.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES31.GL_TEXTURE_MAG_FILTER, GLES31.GL_LINEAR)
        GLES31.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES31.GL_TEXTURE_WRAP_S, GLES31.GL_CLAMP_TO_EDGE)
        GLES31.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES31.GL_TEXTURE_WRAP_T, GLES31.GL_CLAMP_TO_EDGE)

        surfaceTexture = SurfaceTexture(oesTextureId).also { st ->
            onSurfaceTextureReady(st)
        }
    }

    override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) {
        viewWidth = width.coerceAtLeast(1)
        viewHeight = height.coerceAtLeast(1)
        GLES31.glViewport(0, 0, width, height)
    }

    override fun onDrawFrame(gl: GL10?) {
        val st = surfaceTexture ?: return
        st.updateTexImage()
        st.getTransformMatrix(stMatrix)

        GLES31.glClear(GLES31.GL_COLOR_BUFFER_BIT)
        GLES31.glUseProgram(program)

        GLES31.glActiveTexture(GLES31.GL_TEXTURE0)
        GLES31.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTextureId)

        GLES31.glUniformMatrix4fv(uStMatrixLoc, 1, false, stMatrix, 0)
        val p = activeProfile
        GLES31.glUniform1i(uProfileLoc, p.id)
        GLES31.glUniform1f(uContrastLoc, p.contrast)
        GLES31.glUniform1f(uSaturationLoc, p.saturation)
        GLES31.glUniform1f(uWarmthLoc, p.warmth)
        GLES31.glUniform1i(uPeakingLoc, if (focusPeakingEnabled) 1 else 0)
        GLES31.glUniform1i(uZebraLoc, if (zebraEnabled) 1 else 0)
        GLES31.glUniform1i(uMirrorLoc, if (isFrontCamera) 1 else 0)

        val camAspect = if (viewHeight >= viewWidth) {
            previewHeight.toFloat() / previewWidth.toFloat()
        } else {
            previewWidth.toFloat() / previewHeight.toFloat()
        }
        val viewAspect = viewWidth.toFloat() / viewHeight.toFloat()
        val scaleX = if (camAspect > viewAspect) camAspect / viewAspect else 1.0f
        val scaleY = if (camAspect < viewAspect) viewAspect / camAspect else 1.0f
        GLES31.glUniform2f(uScaleLoc, scaleX, scaleY)

        quadVertices.position(0)
        GLES31.glEnableVertexAttribArray(0)
        GLES31.glVertexAttribPointer(0, 2, GLES31.GL_FLOAT, false, 16, quadVertices)

        quadVertices.position(2)
        GLES31.glEnableVertexAttribArray(1)
        GLES31.glVertexAttribPointer(1, 2, GLES31.GL_FLOAT, false, 16, quadVertices)

        GLES31.glDrawArrays(GLES31.GL_TRIANGLE_STRIP, 0, 4)

        GLES31.glDisableVertexAttribArray(0)
        GLES31.glDisableVertexAttribArray(1)
    }

    fun release() {
        surfaceTexture?.release()
        surfaceTexture = null
    }

    private fun buildProgram(vsSrc: String, fsSrc: String): Int {
        val vs = compileShader(GLES31.GL_VERTEX_SHADER, vsSrc)
        val fs = compileShader(GLES31.GL_FRAGMENT_SHADER, fsSrc)
        return GLES31.glCreateProgram().also { prog ->
            GLES31.glAttachShader(prog, vs)
            GLES31.glAttachShader(prog, fs)
            GLES31.glLinkProgram(prog)
            GLES31.glDeleteShader(vs)
            GLES31.glDeleteShader(fs)
        }
    }

    private fun compileShader(type: Int, src: String): Int {
        return GLES31.glCreateShader(type).also { shader ->
            GLES31.glShaderSource(shader, src)
            GLES31.glCompileShader(shader)
        }
    }

    companion object {
        private const val VERTEX_SHADER = """#version 310 es
            layout(location = 0) in vec2 aPos;
            layout(location = 1) in vec2 aTexCoord;
            uniform mat4 uStMatrix;
            uniform int uMirror;
            uniform vec2 uScale;
            out vec2 vTexCoord;
            void main() {
                gl_Position = vec4(aPos * uScale, 0.0, 1.0);
                vec2 tc = aTexCoord;
                if (uMirror == 1) {
                    tc.x = 1.0 - tc.x;
                }
                vTexCoord = (uStMatrix * vec4(tc, 0.0, 1.0)).xy;
            }
        """

        private const val FRAGMENT_SHADER = """#version 310 es
            #extension GL_OES_EGL_image_external_essl3 : require
            precision mediump float;
            in vec2 vTexCoord;
            uniform samplerExternalOES sTexture;
            uniform int uProfile;
            uniform float uContrast;
            uniform float uSaturation;
            uniform float uWarmth;
            uniform int uPeaking;
            uniform int uZebra;
            out vec4 fragColor;

            vec3 filmicTone(vec3 x) {
                vec3 a = x * (x + 0.0245786) - 0.000090537;
                vec3 b = x * (0.983729 * x + 0.4329510) + 0.238081;
                return clamp(a / b, 0.0, 1.0);
            }

            void main() {
                vec3 col = texture(sTexture, vTexCoord).rgb;
                if (uProfile == 3) {
                    float luma = dot(col, vec3(0.2126, 0.7152, 0.0722));
                    col = filmicTone(vec3(luma) * uContrast);
                } else if (uProfile == 4) {
                    col = filmicTone(col * uContrast);
                    float luma = dot(col, vec3(0.2126, 0.7152, 0.0722));
                    vec3 shadows = vec3(0.0, 0.08, 0.12) * (1.0 - luma);
                    vec3 highlights = vec3(0.12, 0.05, -0.04) * luma;
                    col = clamp(mix(vec3(luma), col, uSaturation) + shadows + highlights, 0.0, 1.0);
                } else if (uProfile != 2) {
                    col = filmicTone(col * uContrast);
                    float luma = dot(col, vec3(0.2126, 0.7152, 0.0722));
                    col = mix(vec3(luma), col, uSaturation);
                    col.r = clamp(col.r + uWarmth, 0.0, 1.0);
                    col.b = clamp(col.b - uWarmth * 0.6, 0.0, 1.0);
                }
                if (uZebra == 1) {
                    float lumaZ = dot(col, vec3(0.2126, 0.7152, 0.0722));
                    if (lumaZ > 0.94) {
                        float stripe = step(0.5, fract((gl_FragCoord.x + gl_FragCoord.y) * 0.08));
                        col = mix(col, vec3(1.0, 0.2, 0.2), stripe * 0.7);
                    }
                }
                if (uPeaking == 1) {
                    vec2 step = vec2(1.0 / 1080.0, 1.0 / 1920.0);
                    float c = dot(col, vec3(0.299, 0.587, 0.114));
                    float r = dot(texture(sTexture, vTexCoord + vec2(step.x, 0.0)).rgb, vec3(0.299, 0.587, 0.114));
                    float d = dot(texture(sTexture, vTexCoord + vec2(0.0, step.y)).rgb, vec3(0.299, 0.587, 0.114));
                    float edge = abs(c - r) + abs(c - d);
                    if (edge > 0.12) {
                        col = mix(col, vec3(0.1, 1.0, 0.3), 0.85);
                    }
                }
                fragColor = vec4(col, 1.0);
            }
        """
    }
}
