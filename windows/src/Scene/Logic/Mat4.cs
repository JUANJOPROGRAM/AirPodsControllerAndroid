namespace ControlAirPods.Scene;

/// <summary>Matrices 4x4 por columnas (como OpenGL), sin depender de la interfaz para poder probarlas.</summary>
internal static class Mat4
{
    public static float[] Identity()
    {
        var m = new float[16];
        m[0] = m[5] = m[10] = m[15] = 1f;
        return m;
    }

    public static float[] Translation(float x, float y, float z)
    {
        var m = Identity();
        m[12] = x;
        m[13] = y;
        m[14] = z;
        return m;
    }

    public static float[] Scale(float x) => Scale(x, x, x);

    public static float[] Scale(float x, float y, float z)
    {
        var m = Identity();
        m[0] = x;
        m[5] = y;
        m[10] = z;
        return m;
    }

    public static float[] RotationX(float a)
    {
        var m = Identity();
        m[5] = MathF.Cos(a);
        m[6] = MathF.Sin(a);
        m[9] = -MathF.Sin(a);
        m[10] = MathF.Cos(a);
        return m;
    }

    public static float[] RotationY(float a)
    {
        var m = Identity();
        m[0] = MathF.Cos(a);
        m[2] = -MathF.Sin(a);
        m[8] = MathF.Sin(a);
        m[10] = MathF.Cos(a);
        return m;
    }

    public static float[] RotationZ(float a)
    {
        var m = Identity();
        m[0] = MathF.Cos(a);
        m[1] = MathF.Sin(a);
        m[4] = -MathF.Sin(a);
        m[5] = MathF.Cos(a);
        return m;
    }

    /// <summary>Profundidad en -1..1 como OpenGL; el sombreador la pasa a 0..1.</summary>
    public static float[] Perspective(float fovY, float aspect, float near, float far)
    {
        var m = new float[16];
        var f = 1f / MathF.Tan(fovY / 2f);
        m[0] = f / aspect;
        m[5] = f;
        m[10] = (far + near) / (near - far);
        m[11] = -1f;
        m[14] = 2f * far * near / (near - far);
        return m;
    }

    /// <summary>Producto aplicado de derecha a izquierda: Multiply(a, b, c) transforma con c, luego b, luego a.</summary>
    public static float[] Multiply(params float[][] matrices)
    {
        var a = matrices[0];
        for (var n = 1; n < matrices.Length; n++)
        {
            var b = matrices[n];
            var product = new float[16];
            for (var i = 0; i < 16; i++)
            {
                var row = i % 4;
                var column = i - row;
                product[i] = a[row] * b[column] + a[row + 4] * b[column + 1] + a[row + 8] * b[column + 2] + a[row + 12] * b[column + 3];
            }
            a = product;
        }
        return a;
    }

    public static (float X, float Y, float Z) TransformPoint(float[] m, float x, float y, float z) => (
        m[0] * x + m[4] * y + m[8] * z + m[12],
        m[1] * x + m[5] * y + m[9] * z + m[13],
        m[2] * x + m[6] * y + m[10] * z + m[14]);
}
