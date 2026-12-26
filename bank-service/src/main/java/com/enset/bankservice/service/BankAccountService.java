package com.enset.bankservice.service;

import com.enset.bankservice.dto.BankAccountDTOResponse;
import com.enset.bankservice.dto.BankAccountRequestDTO;
import com.enset.bankservice.entity.BankAccount;

import java.util.List;

public interface BankAccountService {
    BankAccount createBankAccount(BankAccountRequestDTO bankAccountRequestDTO);
    List<BankAccountDTOResponse> getAllBankAccounts();
    BankAccount getBankAccountId(String accountId);
    void crediter(String accountId, double montant);
    void debiter(String accountId, double montant);

}
