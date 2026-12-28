package com.enset.bankservice.service;

import com.enset.bankservice.client.CustomerClient;
import com.enset.bankservice.client.dto.Customer;
import com.enset.bankservice.dao.BankAccountRepo;
import com.enset.bankservice.dto.BankAccountDTOResponse;
import com.enset.bankservice.dto.BankAccountRequestDTO;
import com.enset.bankservice.entity.BankAccount;
import com.enset.bankservice.exception.BankAccountNotFoundException;
import com.enset.bankservice.mapper.BankAccountMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.mcp.annotation.McpTool;
import org.springframework.ai.mcp.annotation.McpToolParam;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class BankAccountServiceImpl implements BankAccountService {

    private final BankAccountRepo bankAccountRepo;
    private final CustomerClient customerClient;
    private final BankAccountMapper bankAccountMapper;

    @McpTool(description = """
    Create a bank account with a balance, an account type
    (CURRENT_ACCOUNT or SAVING_ACCOUNT), and an existing customer ID.
    """)
    @Override
    public BankAccount createBankAccount(
            @McpToolParam(description = "The bank account details: balance, type, and customerId")
            BankAccountRequestDTO bankAccountRequestDTO) {

        Customer customer = customerClient.getCustomerById(
                bankAccountRequestDTO.getCustomerId()
        );

        if (customer == null) {
            throw new IllegalArgumentException(
                    "Customer not found: " + bankAccountRequestDTO.getCustomerId()
            );
        }

        BankAccount bankAccount = bankAccountMapper.fromRequesttoDTO(bankAccountRequestDTO);
        bankAccount.setCustomer(customer);

        return bankAccountRepo.save(bankAccount);
    }

    @McpTool(description = "get all bank accounts")
    @Override
    public List<BankAccountDTOResponse> getAllBankAccounts() {
        List<BankAccount> bankAccountList = bankAccountRepo.findAll();
        return bankAccountList.stream().map(bankAccount -> {
            Customer customer = customerClient.getCustomerById(bankAccount.getCustomerId());
            bankAccount.setCustomer(customer);
            return bankAccountMapper.toDto(bankAccount);
        }).toList();
    }

    @McpTool(description = "get bank account by accountId")
    @Override
    public BankAccount getBankAccountId(@McpToolParam(description = "account id") String accountId) {

        BankAccount bankAccount = bankAccountRepo.findById(accountId).orElseThrow(() -> new BankAccountNotFoundException("bank account with id " + accountId));
        Customer customer = null;
        try {
            customer = customerClient.getCustomerById(bankAccount.getCustomerId());
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        bankAccount.setCustomer(customer);
        return bankAccount;
    }

}
