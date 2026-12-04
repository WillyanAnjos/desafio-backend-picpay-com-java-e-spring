package com.willyan.picpay.service;

import com.willyan.picpay.controller.dto.TransferDto;
import com.willyan.picpay.entity.Transfer;
import com.willyan.picpay.entity.Wallet;
import com.willyan.picpay.exception.InsufficientBalanceException;
import com.willyan.picpay.exception.TransferNotAllowedForWalletTypeException;
import com.willyan.picpay.exception.TransferNotAuthorizedException;
import com.willyan.picpay.exception.WalletNotFoundException;
import com.willyan.picpay.repository.TransferRepository;
import com.willyan.picpay.repository.WalletRepository;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import org.springframework.stereotype.Service;

import java.util.concurrent.CompletableFuture;

@Service
public class TransferService {

    private final AuthorizationService authorizationService;
    private final NotificationService notificationService;
    private final TransferRepository transferRepository;
    private final WalletRepository walletRepository;

    public TransferService(AuthorizationService authorizationService, NotificationService notificationService, TransferRepository transferRepository, WalletRepository walletRepository) {
        this.authorizationService = authorizationService;
        this.notificationService = notificationService;
        this.transferRepository = transferRepository;
        this.walletRepository = walletRepository;
    }


    @Transactional
    public Transfer transfer(@Valid TransferDto transferDto) {
        var sender = walletRepository.findById(transferDto.payer())
            .orElseThrow(() -> new WalletNotFoundException(transferDto.payer()));

        var receiver = walletRepository.findById(transferDto.payee())
                .orElseThrow(() -> new WalletNotFoundException(transferDto.payee()));

        validateTransfer(transferDto,sender);

        sender.debit(transferDto.value());
        receiver.credit(transferDto.value());

        var transfer = new Transfer(
                sender,
                receiver,
                transferDto.value()
        );

        walletRepository.save(sender);
        walletRepository.save(receiver);
        var transferResult = transferRepository.save(transfer);

        CompletableFuture.runAsync(() -> notificationService.sendNotification(transfer));

        return transferResult;
    }

    private void validateTransfer(@Valid TransferDto transferDto, Wallet sender) {
        if (!sender.isTransferAllowedForWalletType()) {
            throw  new TransferNotAllowedForWalletTypeException();
        }

        if(!sender.isBalancerEqualOrGreatherThan(transferDto.value())) {
            throw new InsufficientBalanceException();
        }

        if (!authorizationService.isAuthorized(transferDto)) {
            throw new TransferNotAuthorizedException();
        }
    }
}
