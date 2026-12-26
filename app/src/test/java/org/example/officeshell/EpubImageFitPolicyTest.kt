package org.example.officeshell

import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.roundToInt

class EpubImageFitPolicyTest {
    @Test fun calibratedWiderThanIntrinsicImageFitsEntireAspectRatio(){
        assertEquals(EpubImageFitPolicy.Fit(860,516),EpubImageFitPolicy.fit(800,480,860,945))
        assertEquals(EpubImageFitPolicy.Fit(807,484),EpubImageFitPolicy.fit(800,480,807,945))
        assertEquals(EpubImageFitPolicy.Fit(800,480),EpubImageFitPolicy.fit(800,480,800,945))
        assertEquals(EpubImageFitPolicy.Fit(720,432),EpubImageFitPolicy.fit(800,480,720,945))
    }
    @Test fun existingHeightCapFitsWideTallAndSquareImagesWithoutExceedingWidth(){
        assertEquals(EpubImageFitPolicy.Fit(1575,945),EpubImageFitPolicy.fit(800,480,2000,945))
        assertEquals(EpubImageFitPolicy.Fit(567,945),EpubImageFitPolicy.fit(480,800,860,945))
        assertEquals(EpubImageFitPolicy.Fit(360,360),EpubImageFitPolicy.fit(500,500,860,360))
        assertEquals(EpubImageFitPolicy.Fit(0,0),EpubImageFitPolicy.fit(800,480,0,945))
        assertEquals(EpubImageFitPolicy.Fit(0,0),EpubImageFitPolicy.fit(800,480,860,0))
    }
    @Test fun variedDensitiesAndAspectsRoundOneEdgeWithoutCropOrLetterboxArea(){
        for(density in listOf(1f,1.25f,1.5f,2f,2.625f,3f,4f))
            for(paneDp in listOf(1,180,320,344,500,1000))
                for((w,h) in listOf(800 to 480,480 to 800,800 to 801,1 to 1024,1024 to 1,1 to 1,1024 to 1024)){
                    val available=(paneDp*density).roundToInt();val cap=(360*density).roundToInt()
                    val fit=EpubImageFitPolicy.fit(w,h,available,cap)
                    assertTrue(fit.width in 1..available&&fit.height in 1..cap)
                    assertTrue(fit.width==available||fit.height==cap)
                    // At an extreme aspect and tiny available pixels the
                    // non-limiting edge is at least one pixel; otherwise
                    // nearest integer rounding leaves at most one pixel.
                    assertTrue(abs(fit.width.toLong()*h-fit.height.toLong()*w)<=maxOf(w,h).toLong())
                }
    }
    @Test fun invalidSourceDimensionsOrNegativeConstraintsRefused(){
        assertThrows(IllegalArgumentException::class.java){EpubImageFitPolicy.fit(0,480,860,945)}
        assertThrows(IllegalArgumentException::class.java){EpubImageFitPolicy.fit(1025,480,860,945)}
        assertThrows(IllegalArgumentException::class.java){EpubImageFitPolicy.fit(800,480,-1,945)}
        assertThrows(IllegalArgumentException::class.java){EpubImageFitPolicy.fit(800,480,860,-1)}
    }
}
