#ifndef MH_GLES_LIGHTING_H
#define MH_GLES_LIGHTING_H

#include <math.h>
#include <string.h>

/* The D3D row-vector matrix is uploaded to GL column-major. Normals need the
 * inverse transpose of its linear part so they stay perpendicular to the
 * surface even when the axes have different scales. */
static inline void mh_gles_normal_matrix(const float transform[16], float normal[9]) {
    const float a = transform[0], b = transform[4], c = transform[8];
    const float d = transform[1], e = transform[5], f = transform[9];
    const float g = transform[2], h = transform[6], i = transform[10];
    const float cofactor[9] = {
        e*i - f*h, c*h - b*i, b*f - c*e,
        f*g - d*i, a*i - c*g, c*d - a*f,
        d*h - e*g, b*g - a*h, a*e - b*d,
    };
    const float determinant = a*cofactor[0] + b*cofactor[3] + c*cofactor[6];
    if (!isfinite(determinant) || fabsf(determinant) < 1e-12f) {
        static const float identity[9] = {1,0,0, 0,1,0, 0,0,1};
        memcpy(normal, identity, sizeof identity);
        return;
    }
    const float inverse = 1.0f / determinant;
    for (unsigned k = 0; k < 9; ++k) normal[k] = cofactor[k] * inverse;
}

#endif
