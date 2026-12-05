package io.solaris.truckernav;

final class TruckProfile {
    final int heightInches;
    final int lengthInches;
    final int grossPounds;

    TruckProfile(int heightFeet, int heightRemainder, int lengthFeet, int lengthRemainder, int weight) {
        heightInches = inches(heightFeet, heightRemainder, 16, "Height");
        lengthInches = inches(lengthFeet, lengthRemainder, 26, "Overall length");
        if (weight <= 0) {
            throw new IllegalArgumentException("Enter the loaded gross weight in pounds.");
        }
        grossPounds = weight;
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
