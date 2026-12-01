package com.l1ghts.client.analysis;

import java.util.Arrays;
import java.util.List;

/** Kleine statistische Hilfsfunktionen (ohne externe Bibliotheken). NaN bedeutet "nicht berechenbar". */
public final class Stats {
	private Stats() {}

	public static double mean(double[] a) {
		if (a.length == 0) return Double.NaN;
		double s = 0;
		for (double v : a) s += v;
		return s / a.length;
	}

	public static double mean(List<Double> a) {
		return mean(a.stream().mapToDouble(Double::doubleValue).toArray());
	}

	public static double median(double[] a) {
		if (a.length == 0) return Double.NaN;
		double[] c = a.clone();
		Arrays.sort(c);
		int n = c.length;
		return n % 2 == 1 ? c[n / 2] : (c[n / 2 - 1] + c[n / 2]) / 2.0;
	}

	public static double percentile(double[] a, double p) {
		if (a.length == 0) return Double.NaN;
		double[] c = a.clone();
		Arrays.sort(c);
		double idx = p / 100.0 * (c.length - 1);
		int lo = (int) Math.floor(idx), hi = (int) Math.ceil(idx);
		return c[lo] + (c[hi] - c[lo]) * (idx - lo);
	}

	/** Stichproben-Standardabweichung. */
	public static double std(double[] a) {
		if (a.length < 2) return Double.NaN;
		double m = mean(a), s = 0;
		for (double v : a) s += (v - m) * (v - m);
		return Math.sqrt(s / (a.length - 1));
	}

	/** Steigung der Regressionsgeraden y = a + b*x. */
	public static double slope(double[] x, double[] y) {
		int n = Math.min(x.length, y.length);
		if (n < 2) return Double.NaN;
		double mx = 0, my = 0;
		for (int i = 0; i < n; i++) { mx += x[i]; my += y[i]; }
		mx /= n;
		my /= n;
		double num = 0, den = 0;
		for (int i = 0; i < n; i++) {
			num += (x[i] - mx) * (y[i] - my);
			den += (x[i] - mx) * (x[i] - mx);
		}
		return den == 0 ? Double.NaN : num / den;
	}

	public static double pearson(double[] x, double[] y) {
		int n = Math.min(x.length, y.length);
		if (n < 3) return Double.NaN;
		double mx = 0, my = 0;
		for (int i = 0; i < n; i++) { mx += x[i]; my += y[i]; }
		mx /= n;
		my /= n;
		double sxy = 0, sxx = 0, syy = 0;
		for (int i = 0; i < n; i++) {
			double dx = x[i] - mx, dy = y[i] - my;
			sxy += dx * dy;
			sxx += dx * dx;
			syy += dy * dy;
		}
		if (sxx == 0 || syy == 0) return Double.NaN;
		return sxy / Math.sqrt(sxx * syy);
	}

	public static double clamp(double v, double lo, double hi) {
		return Math.max(lo, Math.min(hi, v));
	}

	public static boolean ok(double v) {
		return !Double.isNaN(v) && !Double.isInfinite(v);
	}
}
