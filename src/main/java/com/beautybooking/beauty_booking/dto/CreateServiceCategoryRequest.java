
package com.beautybooking.beauty_booking.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateServiceCategoryRequest(

        // شناسه دسته‌بندی در دیتابیس از نوع varchar(50) و کلید اصلی است و
        // به صورت خودکار تولید نمی‌شود؛ بنابراین کلاینت باید آن را بفرستد.
        @NotBlank(message = "شناسه دسته‌بندی الزامی است")
        @Size(max = 50,
                message = "شناسه دسته‌بندی نباید بیشتر از 50 کاراکتر باشد")
        @Pattern(
                regexp = "^[a-z0-9]+(?:-[a-z0-9]+)*$",
                message = "شناسه دسته‌بندی باید فقط شامل حروف کوچک انگلیسی، "
                        + "رقم و خط تیره باشد"
        )
        String id,

        @NotBlank(message = "نام دسته‌بندی الزامی است")
        @Size(max = 100,
                message = "نام دسته‌بندی نباید بیشتر از 100 کاراکتر باشد")
        String name

) {
}
