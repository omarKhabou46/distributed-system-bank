package com.enset.bankservice.dto;

import com.enset.bankservice.entity.enimiration.AccountType;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter @Setter @AllArgsConstructor @NoArgsConstructor
public class BankAccountRequestDTO {
    private BigDecimal balance;
    private AccountType type;
    private Long customerId;
}
