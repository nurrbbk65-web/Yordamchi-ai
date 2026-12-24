package uz.yordamchi.quyon.gl

import android.content.Context
import android.opengl.GLSurfaceView

/**
 * GLSurfaceView that draws the animated 3D bunny. Tapping it makes the bunny hop.
 */
class BunnyGLView(context: Context, controller: BunnyController) : GLSurfaceView(context) {

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 16, 0)
        setPreserveEGLContextOnPause(true)
        setRenderer(BunnyRenderer(controller))
        renderMode = RENDERMODE_CONTINUOUSLY
        contentDescription = "Animatsiyali 3D quyoncha"
        isClickable = true
        setOnClickListener { controller.hop() }
    }
}
