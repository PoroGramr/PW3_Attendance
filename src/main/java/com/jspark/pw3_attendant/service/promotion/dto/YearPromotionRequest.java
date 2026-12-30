package com.jspark.pw3_attendant.service.promotion.dto;

/** dryRun을 생략하면 미리보기만 한다. */
public record YearPromotionRequest(Integer fromYear, Boolean dryRun) {

    public boolean isDryRun() {
        return !Boolean.FALSE.equals(dryRun);
    }
}
