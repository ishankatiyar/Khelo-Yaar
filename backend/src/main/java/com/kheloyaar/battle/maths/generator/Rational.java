package com.kheloyaar.battle.maths.generator;

import java.math.BigInteger;

/** Canonical exact values make equivalent fractions equal before options are shuffled. */
public record Rational(BigInteger numerator, BigInteger denominator) {
    public Rational {
        if(denominator.signum()==0)throw new IllegalArgumentException("Zero denominator");
        if(denominator.signum()<0){numerator=numerator.negate();denominator=denominator.negate();}
        var gcd=numerator.gcd(denominator);numerator=numerator.divide(gcd);denominator=denominator.divide(gcd);
    }
    public static Rational of(long n){return new Rational(BigInteger.valueOf(n),BigInteger.ONE);}
    public static Rational of(long n,long d){return new Rational(BigInteger.valueOf(n),BigInteger.valueOf(d));}
    public Rational add(Rational b){return new Rational(numerator.multiply(b.denominator).add(b.numerator.multiply(denominator)),denominator.multiply(b.denominator));}
    public Rational subtract(Rational b){return add(new Rational(b.numerator.negate(),b.denominator));}
    public Rational multiply(Rational b){return new Rational(numerator.multiply(b.numerator),denominator.multiply(b.denominator));}
    @Override public String toString(){return denominator.equals(BigInteger.ONE)?numerator.toString():numerator+"/"+denominator;}
}
