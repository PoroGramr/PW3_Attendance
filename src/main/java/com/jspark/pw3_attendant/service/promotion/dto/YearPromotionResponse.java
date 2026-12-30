package com.jspark.pw3_attendant.service.promotion.dto;

import java.util.List;

public record YearPromotionResponse(
        boolean dryRun,
        int fromYear,
        int toYear,
        int promotedCount,
        int graduatedCount,
        int alreadyAssignedCount,
        List<String> createdClassRooms,
        List<ClassPromotion> classes
) {
    /** toClassName이 null이면 졸업 */
    public record ClassPromotion(String fromClassName, String toClassName, int studentCount) {
    }
}
