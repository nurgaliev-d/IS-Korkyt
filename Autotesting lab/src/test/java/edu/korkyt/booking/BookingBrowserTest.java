package edu.korkyt.booking;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.Duration;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.openqa.selenium.By;
import org.openqa.selenium.chrome.ChromeDriver;
import org.openqa.selenium.chrome.ChromeOptions;
import org.openqa.selenium.support.ui.ExpectedConditions;
import org.openqa.selenium.support.ui.Select;
import org.openqa.selenium.support.ui.WebDriverWait;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;

@Tag("browser")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BookingBrowserTest {
    @LocalServerPort
    private int port;

    private ChromeDriver browser;
    private WebDriverWait wait;

    @BeforeEach
    void openApp() {
        var options = new ChromeOptions();
        options.addArguments("--headless=new", "--window-size=1280,900");
        browser = new ChromeDriver(options);
        wait = new WebDriverWait(browser, Duration.ofSeconds(10));
        browser.get("http://127.0.0.1:" + port + "/");
    }

    @AfterEach
    void closeBrowser() {
        if (browser != null) {
            browser.quit();
        }
    }

    @Test
    void systemBookingSurvivesPageRefreshAndCanBeCancelled() {
        assertEquals("Lab Equipment Booking", browser.getTitle());
        book("Aida System", "2030-04-11T10:00", "2030-04-11T11:00");
        waitForText("booking-status", "Booking confirmed.");
        wait.until(ExpectedConditions.visibilityOfElementLocated(bookingRow("Aida System")));

        browser.navigate().refresh();
        wait.until(ExpectedConditions.visibilityOfElementLocated(bookingRow("Aida System")));
        cancel("Aida System");
    }

    @Test
    void acceptanceStudentCanChooseAnotherSlotAfterAConflict() {
        book("Aida Acceptance", "2030-04-12T10:00", "2030-04-12T11:00");
        waitForText("booking-status", "Booking confirmed.");

        book("Arman Acceptance", "2030-04-12T10:30", "2030-04-12T11:30");
        waitForText("booking-status", "This equipment is already booked during that time.");
        assertEquals(0, browser.findElements(bookingRow("Arman Acceptance")).size());

        book("Arman Acceptance", "2030-04-12T11:00", "2030-04-12T12:00");
        waitForText("booking-status", "Booking confirmed.");
        wait.until(ExpectedConditions.visibilityOfElementLocated(bookingRow("Arman Acceptance")));
        cancel("Aida Acceptance");
        cancel("Arman Acceptance");
    }

    private void book(String student, String start, String end) {
        wait.until(ExpectedConditions.elementToBeClickable(By.id("book-button")));
        new Select(browser.findElement(By.id("equipment"))).selectByValue("oscilloscope");
        var name = browser.findElement(By.id("student-name"));
        name.clear();
        name.sendKeys(student);
        setDateTime("start", start);
        setDateTime("end", end);
        browser.findElement(By.id("book-button")).click();
    }

    private void setDateTime(String id, String value) {
        browser.executeScript("arguments[0].value = arguments[1];", browser.findElement(By.id(id)), value);
    }

    private void cancel(String student) {
        wait.until(ExpectedConditions.elementToBeClickable(
                By.cssSelector("button[aria-label='Cancel booking for " + student + "']"))).click();
        wait.until(ExpectedConditions.invisibilityOfElementLocated(bookingRow(student)));
    }

    private By bookingRow(String student) {
        return By.xpath("//tbody[@id='booking-list']/tr[td[2]='" + student + "']");
    }

    private void waitForText(String id, String message) {
        wait.until(ExpectedConditions.textToBe(By.id(id), message));
    }
}
