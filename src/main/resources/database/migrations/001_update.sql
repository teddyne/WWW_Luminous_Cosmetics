USE LUMINOUS_DB;
ALTER TABLE Orders
    ADD COLUMN vietqr_claimed_at DATETIME NULL AFTER cancelledAt

UPDATE Notification SET requestID = NULL WHERE requestID IS NOT NULL;
ALTER TABLE Notification DROP FOREIGN KEY fk_notif_request;
DROP TABLE IF EXISTS ReturnRequest;
USE LUMINOUS_DB;
ALTER TABLE Orders DROP CONSTRAINT chk_orders_status;
ALTER TABLE Orders ADD CONSTRAINT chk_orders_status
    CHECK (status IN ('PENDING','CONFIRMED','SHIPPING','DELIVERED','COMPLETED','CANCELLED','RETURNED'));

-- 2. Lam lai phan cot cua 006 (neu 006 chua chay): dang nhap Google/Facebook + tra hang.
ALTER TABLE `User`
    ADD COLUMN IF NOT EXISTS provider VARCHAR(20) NOT NULL DEFAULT 'LOCAL' AFTER gender,
    ADD COLUMN IF NOT EXISTS providerId VARCHAR(255) NULL AFTER provider;
ALTER TABLE Orders
    ADD COLUMN IF NOT EXISTS returnedAt DATETIME NULL AFTER completedAt,
    ADD COLUMN IF NOT EXISTS returnReason VARCHAR(500) NULL AFTER cancelReason;
-- Hoan tien don huy / tra hang (trang Don mua, modal huy don + modal tra hang).
-- Chay 1 lan bang tay (giong file 001_update.sql). ddl-auto=validate nen
-- Hibernate khong tu tao bang.
CREATE TABLE IF NOT EXISTS `OrderRefund` (
                                             `refundID` INT NOT NULL AUTO_INCREMENT,
                                             `orderID` INT NOT NULL UNIQUE,
                                             `method` VARCHAR(20) NULL,
                                             `status` VARCHAR(20) NOT NULL DEFAULT 'PENDING',
                                             `amount` DECIMAL(12,2) NOT NULL,
                                             `bankName` VARCHAR(100) NULL,
                                             `accountNumber` VARCHAR(50) NULL,
                                             `accountHolder` VARCHAR(100) NULL,
                                             `momoPhone` VARCHAR(20) NULL,
                                             `requestedAt` DATETIME NOT NULL,
                                             `processedAt` DATETIME NULL,
                                             `processedBy` INT NULL,
                                             `transactionCode` VARCHAR(100) NULL,
                                             `proofUrl` VARCHAR(255) NULL,
                                             `note` VARCHAR(500) NULL,
                                             PRIMARY KEY (`refundID`),
                                             CONSTRAINT `fk_refund_order` FOREIGN KEY (`orderID`) REFERENCES `Orders` (`orderID`)
);

-- Lich su xu ly hoan tien: moi buoc la 1 dong (gui yeu cau / da chuyen tien),
-- hien timeline o chi tiet don cho ca khach va admin.
CREATE TABLE IF NOT EXISTS `RefundHistory` (
                                               `historyID` INT NOT NULL AUTO_INCREMENT,
                                               `refundID` INT NOT NULL,
                                               `orderID` INT NOT NULL,
                                               `action` VARCHAR(20) NOT NULL,
                                               `actorName` VARCHAR(100) NULL,
                                               `note` VARCHAR(500) NULL,
                                               `proofUrl` VARCHAR(255) NULL,
                                               `createdAt` DATETIME NOT NULL,
                                               PRIMARY KEY (`historyID`),
                                               CONSTRAINT `fk_refund_history_refund` FOREIGN KEY (`refundID`) REFERENCES `OrderRefund` (`refundID`),
                                               CONSTRAINT `fk_refund_history_order` FOREIGN KEY (`orderID`) REFERENCES `Orders` (`orderID`)
);

CREATE TABLE IF NOT EXISTS ReturnRequest (
                                             requestID INT AUTO_INCREMENT PRIMARY KEY,
                                             orderID INT NOT NULL,
                                             userID INT NOT NULL,
                                             situation VARCHAR(30) NOT NULL,
                                             reason VARCHAR(255) NOT NULL,
                                             note TEXT NULL,
                                             refundMethod VARCHAR(20) NULL,
                                             refundBankName VARCHAR(100) NULL,
                                             refundAccountNumber VARCHAR(50) NULL,
                                             refundAccountHolder VARCHAR(100) NULL,
                                             refundMomoPhone VARCHAR(20) NULL,
                                             status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
                                             adminNote VARCHAR(500) NULL,
                                             reviewedBy INT NULL,
                                             reviewedAt DATETIME NULL,
                                             createdAt DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                             updatedAt DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
                                             CONSTRAINT fk_return_request_order FOREIGN KEY (orderID) REFERENCES Orders(orderID),
                                             CONSTRAINT fk_return_request_user FOREIGN KEY (userID) REFERENCES `User`(userID),
                                             CONSTRAINT chk_return_request_status CHECK (status IN ('PENDING','APPROVED','REJECTED','CANCELLED'))
);

CREATE TABLE IF NOT EXISTS ReturnRequestMedia (
                                                  mediaID INT AUTO_INCREMENT PRIMARY KEY,
                                                  requestID INT NOT NULL,
                                                  mediaType VARCHAR(10) NOT NULL,
                                                  mediaUrl VARCHAR(500) NOT NULL,
                                                  createdAt DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
                                                  CONSTRAINT fk_return_media_request FOREIGN KEY (requestID) REFERENCES ReturnRequest(requestID) ON DELETE CASCADE,
                                                  CONSTRAINT chk_return_media_type CHECK (mediaType IN ('IMAGE','VIDEO'))
);
ALTER TABLE Notification MODIFY userID INT NULL;
ALTER TABLE Notification ADD COLUMN scope VARCHAR(20) NOT NULL DEFAULT 'USER';
ALTER TABLE FlashSale
    ADD COLUMN recurringDaily TINYINT(1) NOT NULL DEFAULT 0,
    ADD COLUMN recurringStartTime TIME NULL,
    ADD COLUMN recurringEndTime TIME NULL;
ALTER TABLE FlashSale
    ADD COLUMN recurringStartDate DATE NULL,
    ADD COLUMN recurringEndDate DATE NULL;