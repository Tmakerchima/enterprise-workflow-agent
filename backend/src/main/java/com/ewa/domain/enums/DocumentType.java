package com.ewa.domain.enums;

public enum DocumentType {
    BANK_STATEMENT("银行对账单/流水"),
    INVOICE("增值税发票"),
    SALES_RECORD("销售明细表"),
    PURCHASE_RECORD("采购明细表"),
    PAYROLL("月度工资表"),
    CONTRACT("业务合同"),
    OTHER("其他财税资料"),
    UNKNOWN("未识别资料");

    private final String chineseLabel;

    DocumentType(String chineseLabel) {
        this.chineseLabel = chineseLabel;
    }

    public String getChineseLabel() {
        return chineseLabel;
    }
}
