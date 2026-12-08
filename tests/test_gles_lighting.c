#include "gles_lighting.h"
#include <stdio.h>

static void apply(const float matrix[9], const float v[3], float out[3]) {
    for (unsigned row = 0; row < 3; ++row)
        out[row] = matrix[row] * v[0] + matrix[row + 3] * v[1] + matrix[row + 6] * v[2];
}

static int close_to(float actual, float expected) {
    return fabsf(actual - expected) < 1e-6f;
}

int main(void) {
    /* Shear, nonuniform scale, reflection, and translation in a D3D matrix. */
    const float world[16] = {2,0,0,0, 1,3,0,0, 0,0,-4,0, 5,6,7,1};
    const float linear[9] = {2,0,0, 1,3,0, 0,0,-4};
    const float normal[3] = {1,1,1}, tangent_a[3] = {1,-1,0}, tangent_b[3] = {1,0,-1};
    float matrix[9], n[3], a[3], b[3];
    mh_gles_normal_matrix(world, matrix);
    apply(matrix, normal, n);
    apply(linear, tangent_a, a);
    apply(linear, tangent_b, b);
    if (!close_to(n[0]*a[0] + n[1]*a[1] + n[2]*a[2], 0) ||
        !close_to(n[0]*b[0] + n[1]*b[1] + n[2]*b[2], 0) ||
        !close_to(n[2], -0.25f)) {
        fputs("transformed normal lost perpendicularity or reflection\n", stderr);
        return 1;
    }

    const float singular[16] = {0};
    mh_gles_normal_matrix(singular, matrix);
    apply(matrix, normal, n);
    if (!close_to(n[0], 1) || !close_to(n[1], 1) || !close_to(n[2], 1)) {
        fputs("singular transform must leave the object normal usable\n", stderr);
        return 1;
    }
    puts("GLES lighting: perpendicular normals with shear, scaling and reflection; singular fallback passed");
    return 0;
}
