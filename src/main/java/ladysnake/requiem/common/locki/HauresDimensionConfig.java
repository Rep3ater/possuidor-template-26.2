package ladysnake.requiem.common.locki;

import net.minecraft.nbt.CompoundTag;

import java.util.Locale;

/**
 * Stores the mathematical terrain parameters and dimensional comportment rules for a dimension.
 * Compatible with TerraMath formula syntax and terrain customization settings.
 */
public final class HauresDimensionConfig {
    public static final String DEFAULT_FORMULA = "sin(x / 16) * 12 + cos(z / 16) * 12";

    private String dimensionId;
    private String formula;
    private double coordinateScale;
    private boolean advancedDensity;
    private double baseHeight;
    private double heightVariation;
    private double smoothing;
    private String noiseType;
    private double noiseScaleX;
    private double noiseScaleY;
    private double noiseScaleZ;
    private double noiseHeightScale;
    private String gravityMode;
    private String timeSpeed;
    private String weatherMode;

    public HauresDimensionConfig(String dimensionId) {
        this.dimensionId = dimensionId == null ? "minecraft:overworld" : dimensionId;
        this.formula = DEFAULT_FORMULA;
        this.coordinateScale = 20.0;
        this.advancedDensity = false;
        this.baseHeight = 64.0;
        this.heightVariation = 16.0;
        this.smoothing = 0.20;
        this.noiseType = "Perlin";
        this.noiseScaleX = 10.0;
        this.noiseScaleY = 10.0;
        this.noiseScaleZ = 10.0;
        this.noiseHeightScale = 5.0;
        this.gravityMode = "normal";
        this.timeSpeed = "normal";
        this.weatherMode = "normal";
    }

    public static HauresDimensionConfig createDefault(String dimensionId) {
        return new HauresDimensionConfig(dimensionId);
    }

    public CompoundTag toNbt() {
        CompoundTag tag = new CompoundTag();
        tag.putString("dimension_id", this.dimensionId);
        tag.putString("formula", this.formula);
        tag.putDouble("coordinate_scale", this.coordinateScale);
        tag.putBoolean("advanced_density", this.advancedDensity);
        tag.putDouble("base_height", this.baseHeight);
        tag.putDouble("height_variation", this.heightVariation);
        tag.putDouble("smoothing", this.smoothing);
        tag.putString("noise_type", this.noiseType);
        tag.putDouble("noise_scale_x", this.noiseScaleX);
        tag.putDouble("noise_scale_y", this.noiseScaleY);
        tag.putDouble("noise_scale_z", this.noiseScaleZ);
        tag.putDouble("noise_height_scale", this.noiseHeightScale);
        tag.putString("gravity_mode", this.gravityMode);
        tag.putString("time_speed", this.timeSpeed);
        tag.putString("weather_mode", this.weatherMode);
        return tag;
    }

    public static HauresDimensionConfig fromNbt(CompoundTag tag) {
        String dim = tag.getString("dimension_id");
        if (dim.isBlank()) dim = "minecraft:overworld";
        HauresDimensionConfig config = new HauresDimensionConfig(dim);
        if (tag.contains("formula")) config.formula = tag.getString("formula");
        if (tag.contains("coordinate_scale")) config.coordinateScale = tag.getDouble("coordinate_scale");
        if (tag.contains("advanced_density")) config.advancedDensity = tag.getBoolean("advanced_density");
        if (tag.contains("base_height")) config.baseHeight = tag.getDouble("base_height");
        if (tag.contains("height_variation")) config.heightVariation = tag.getDouble("height_variation");
        if (tag.contains("smoothing")) config.smoothing = tag.getDouble("smoothing");
        if (tag.contains("noise_type")) config.noiseType = tag.getString("noise_type");
        if (tag.contains("noise_scale_x")) config.noiseScaleX = tag.getDouble("noise_scale_x");
        if (tag.contains("noise_scale_y")) config.noiseScaleY = tag.getDouble("noise_scale_y");
        if (tag.contains("noise_scale_z")) config.noiseScaleZ = tag.getDouble("noise_scale_z");
        if (tag.contains("noise_height_scale")) config.noiseHeightScale = tag.getDouble("noise_height_scale");
        if (tag.contains("gravity_mode")) config.gravityMode = tag.getString("gravity_mode");
        if (tag.contains("time_speed")) config.timeSpeed = tag.getString("time_speed");
        if (tag.contains("weather_mode")) config.weatherMode = tag.getString("weather_mode");
        return config;
    }

    public HauresDimensionConfig copy() {
        return fromNbt(this.toNbt());
    }

    // Getters and setters
    public String dimensionId() { return dimensionId; }
    public void setDimensionId(String dimensionId) { this.dimensionId = dimensionId; }

    public String formula() { return formula; }
    public void setFormula(String formula) { this.formula = formula == null ? "" : formula; }

    public double coordinateScale() { return coordinateScale; }
    public void setCoordinateScale(double coordinateScale) { this.coordinateScale = coordinateScale; }

    public boolean advancedDensity() { return advancedDensity; }
    public void setAdvancedDensity(boolean advancedDensity) { this.advancedDensity = advancedDensity; }

    public double baseHeight() { return baseHeight; }
    public void setBaseHeight(double baseHeight) { this.baseHeight = baseHeight; }

    public double heightVariation() { return heightVariation; }
    public void setHeightVariation(double heightVariation) { this.heightVariation = heightVariation; }

    public double smoothing() { return smoothing; }
    public void setSmoothing(double smoothing) { this.smoothing = smoothing; }

    public String noiseType() { return noiseType; }
    public void setNoiseType(String noiseType) { this.noiseType = noiseType; }

    public double noiseScaleX() { return noiseScaleX; }
    public void setNoiseScaleX(double noiseScaleX) { this.noiseScaleX = noiseScaleX; }

    public double noiseScaleY() { return noiseScaleY; }
    public void setNoiseScaleY(double noiseScaleY) { this.noiseScaleY = noiseScaleY; }

    public double noiseScaleZ() { return noiseScaleZ; }
    public void setNoiseScaleZ(double noiseScaleZ) { this.noiseScaleZ = noiseScaleZ; }

    public double noiseHeightScale() { return noiseHeightScale; }
    public void setNoiseHeightScale(double noiseHeightScale) { this.noiseHeightScale = noiseHeightScale; }

    public String gravityMode() { return gravityMode; }
    public void setGravityMode(String gravityMode) { this.gravityMode = gravityMode; }

    public String timeSpeed() { return timeSpeed; }
    public void setTimeSpeed(String timeSpeed) { this.timeSpeed = timeSpeed; }

    public String weatherMode() { return weatherMode; }
    public void setWeatherMode(String weatherMode) { this.weatherMode = weatherMode; }

    /**
     * Evaluates a mathematical formula expression over coordinates (x, y, z).
     * Supports operators +, -, *, /, %, ^, functions sin, cos, tan, sqrt, abs, floor, ceil,
     * and variables x, y, z, r.
     */
    public double evaluateFormula(double x, double y, double z) {
        String expr = this.formula.trim();
        if (expr.isEmpty()) return 0.0;
        try {
            if (expr.contains("=")) {
                // Equation mode: LHS = RHS -> LHS - RHS
                String[] parts = expr.split("=", 2);
                double lhs = evaluateExpression(parts[0], x, y, z);
                double rhs = evaluateExpression(parts[1], x, y, z);
                return lhs - rhs;
            } else {
                return evaluateExpression(expr, x, y, z);
            }
        } catch (Exception e) {
            return 0.0;
        }
    }

    /**
     * Recursive descent mathematical expression evaluator.
     */
    public static double evaluateExpression(String expression, double x, double y, double z) {
        return new Parser(expression, x, y, z).parse();
    }

    public static boolean isValidFormula(String expression) {
        if (expression == null || expression.isBlank()) return true;
        try {
            if (expression.contains("=")) {
                String[] parts = expression.split("=", 2);
                if (parts[0].isBlank() || parts[1].isBlank()) return false;
                new Parser(parts[0], 1, 1, 1).parse();
                new Parser(parts[1], 1, 1, 1).parse();
            } else {
                new Parser(expression, 1, 1, 1).parse();
            }
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    private static class Parser {
        private final String str;
        private final double x, y, z, r;
        private int pos = -1, ch;

        Parser(String str, double x, double y, double z) {
            this.str = str;
            this.x = x;
            this.y = y;
            this.z = z;
            this.r = Math.sqrt(x * x + z * z);
        }

        void nextChar() {
            ch = (++pos < str.length()) ? str.charAt(pos) : -1;
        }

        boolean eat(int charToEat) {
            while (ch == ' ') nextChar();
            if (ch == charToEat) {
                nextChar();
                return true;
            }
            return false;
        }

        void expect(int expected) {
            if (!eat(expected)) {
                throw new IllegalArgumentException("Expected '" + (char) expected + "' but got " + (ch == -1 ? "end of input" : "'" + (char) ch + "'"));
            }
        }

        double parse() {
            nextChar();
            double val = parseExpression();
            while (ch == ' ') nextChar();
            if (pos < str.length()) throw new IllegalArgumentException("Unexpected: " + (char) ch);
            return val;
        }

        double parseExpression() {
            double v = parseTerm();
            while (true) {
                if (eat('+')) v += parseTerm();
                else if (eat('-')) v -= parseTerm();
                else return v;
            }
        }

        double parseTerm() {
            double v = parseFactor();
            while (true) {
                if (eat('*')) v *= parseFactor();
                else if (eat('/')) {
                    double div = parseFactor();
                    v = (div == 0.0) ? 0.0 : v / div;
                } else if (eat('%')) {
                    double mod = parseFactor();
                    v = (mod == 0.0) ? 0.0 : v % mod;
                } else return v;
            }
        }

        double parseFactor() {
            if (eat('+')) return +parseFactor();
            if (eat('-')) return -parseFactor();

            double v;
            int startPos = this.pos;
            if (eat('(')) {
                v = parseExpression();
                expect(')');
            } else if ((ch >= '0' && ch <= '9') || ch == '.') {
                while ((ch >= '0' && ch <= '9') || ch == '.') nextChar();
                v = Double.parseDouble(str.substring(startPos, this.pos));
            } else if ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || ch == '_') {
                while ((ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z') || (ch >= '0' && ch <= '9') || ch == '_') nextChar();
                String token = str.substring(startPos, this.pos).toLowerCase(Locale.ROOT);
                if (eat('(')) {
                    double arg = parseExpression();
                    if (eat(',')) {
                        double arg2 = parseExpression();
                        expect(')');
                        v = switch (token) {
                            case "min" -> Math.min(arg, arg2);
                            case "max" -> Math.max(arg, arg2);
                            case "pow" -> Math.pow(arg, arg2);
                            default -> arg;
                        };
                    } else {
                        expect(')');
                        v = switch (token) {
                            case "sin" -> Math.sin(arg);
                            case "cos" -> Math.cos(arg);
                            case "tan" -> Math.tan(arg);
                            case "sqrt" -> arg >= 0 ? Math.sqrt(arg) : 0;
                            case "abs" -> Math.abs(arg);
                            case "floor" -> Math.floor(arg);
                            case "ceil" -> Math.ceil(arg);
                            case "round" -> Math.round(arg);
                            case "exp" -> Math.exp(arg);
                            case "log" -> arg > 0 ? Math.log(arg) : 0;
                            default -> throw new IllegalArgumentException("Unknown function: " + token);
                        };
                    }
                } else {
                    v = switch (token) {
                        case "x" -> x;
                        case "y" -> y;
                        case "z" -> z;
                        case "r" -> r;
                        case "pi" -> Math.PI;
                        case "e" -> Math.E;
                        default -> throw new IllegalArgumentException("Unknown variable: " + token);
                    };
                }
            } else {
                throw new IllegalArgumentException("Unexpected character: " + (char) ch);
            }

            if (eat('^')) v = Math.pow(v, parseFactor());

            return v;
        }
    }

    /**
     * Noise evaluator for the live preview and terrain computation.
     */
    public double sampleNoise(double x, double y, double z) {
        if ("None".equalsIgnoreCase(this.noiseType)) return 0.0;
        double sx = this.noiseScaleX <= 0 ? 0.001 : this.noiseScaleX;
        double sy = this.noiseScaleY <= 0 ? 0.001 : this.noiseScaleY;
        double sz = this.noiseScaleZ <= 0 ? 0.001 : this.noiseScaleZ;
        double raw;
        if ("Perlin".equalsIgnoreCase(this.noiseType) || "Normal".equalsIgnoreCase(this.noiseType)) {
            raw = (Math.sin(x / sx) * Math.cos(z / sz) + Math.sin((x + z) / (sx * 1.5))) * 0.5;
        } else if ("Simplex".equalsIgnoreCase(this.noiseType)) {
            raw = Math.sin(x / sx + Math.cos(z / sz)) * Math.cos(z / sz);
        } else if ("Blended".equalsIgnoreCase(this.noiseType)) {
            raw = (Math.sin(x / sx) + Math.cos(z / sz) + Math.sin(y / sy) * 0.5) / 2.5;
        } else {
            raw = Math.sin(x / sx) * Math.cos(z / sz);
        }
        return raw * this.noiseHeightScale;
    }
}
