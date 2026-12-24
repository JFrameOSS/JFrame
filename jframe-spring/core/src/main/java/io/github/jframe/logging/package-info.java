/**
 * HTTP request/response logging with correlation ids, timing and masking.
 *
 * <p>Filters, configured under {@code jframe.logging.filters.<name>} ({@code enabled}, {@code order}):
 * <table>
 * <caption>Filter defaults</caption>
 * <tr><th>Name</th><th>Order</th><th>Enabled by default</th></tr>
 * <tr><td>request-id</td><td>-900</td><td>no</td></tr>
 * <tr><td>transaction-id</td><td>-800</td><td>no</td></tr>
 * <tr><td>request-response</td><td>-700</td><td>yes</td></tr>
 * <tr><td>request-duration</td><td>-600</td><td>yes</td></tr>
 * </table>
 *
 * <p>Masking, excluded paths and body limits are set under {@code jframe.logging}.
 *
 * @see io.github.jframe.autoconfigure.properties.LoggingProperties
 * @see io.github.jframe.logging.filter.MockMvcFilter
 */
package io.github.jframe.logging;
