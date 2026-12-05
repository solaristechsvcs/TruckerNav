package io.solaris.truckernav;

final class TruckProfile {
    final int heightInches;
    final int lengthInches;
    final int loadedPounds;
    final int ratedPounds;

    TruckProfile(int heightFeet, int heightRemainder, int lengthFeet, int lengthRemainder,
                 int loadedPounds, int ratedPounds) {
        heightInches = inches(heightFeet, heightRemainder, 16, "Height");
        lengthInches = inches(lengthFeet, lengthRemainder, 26, "Overall length");
        if (loadedPounds <= 0) {
            throw new IllegalArgumentException("Enter the actual loaded weight in pounds.");
        }
        if (ratedPounds <= 0) {
            throw new IllegalArgumentException("Enter the gross vehicle weight rating (GVWR) in pounds.");
        }
        if (loadedPounds > ratedPounds) {
            throw new IllegalArgumentException("Actual loaded weight exceeds the truck's GVWR.");
        }
        this.loadedPounds = loadedPounds;
        this.ratedPounds = ratedPounds;
    }

    boolean requiresHeightPermit() {
        return heightInches > 162;
    }

    private static int inches(int feet, int remainder, int maximumFeet, String label) {
        if (feet < 0 || feet > maximumFeet || remainder < 0 || remainder > 11
                || (feet == maximumFeet && remainder > 0) || (feet == 0 && remainder == 0)) {
            throw new IllegalArgumentException(label + " must be greater than zero and at most "
                    + maximumFeet + " ft, with inches from 0 to 11.");
        }
        return feet * 12 + remainder;
    }
}
